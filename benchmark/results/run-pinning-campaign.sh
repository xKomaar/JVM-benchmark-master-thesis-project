#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-pinning-campaign.sh \
    [--campaign-id 2026-05-04-benchmark-suite-pinning] \
    [--results-root results] \
    [--repeat-count 3] \
    [--mode native-pin] \
    [--mode sync-good] \
    [--delay-ms 100] \
    [--invocations 30] \
    [--concurrency 5] \
    [--verbose] \
    [--continue-on-error]

The script runs the scenario-07 virtual-thread pinning/JFR experiment against
app-servlet started through :app-servlet:bootRunPinningJfr.

For each mode/repeat it writes:
  - pinning-summary.json
  - pinning-requests.json
  - pinning.jfr
  - jfr-events.txt
  - run-metadata.json

The run fails when the application process cannot be verified or the JFR
recording cannot be read by the jfr CLI.
EOF
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

verbose_log() {
  if [[ "${verbose:-false}" == "true" ]]; then
    printf '[%s] %s\n' "$(date '+%H:%M:%S')" "$*"
  fi
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

validate_positive_integer() {
  local name="$1"
  local value="$2"
  if ! [[ "$value" =~ ^[0-9]+$ ]] || ((value <= 0)); then
    echo "$name must be a positive integer, got: $value" >&2
    exit 1
  fi
}

add_mode() {
  local mode="$1"
  case "$mode" in
    sync-bad|sync-good|native-pin)
      modes+=("$mode")
      ;;
    *)
      echo "Unsupported --mode: $mode. Expected sync-bad, sync-good, or native-pin." >&2
      exit 1
      ;;
  esac
}

wait_for_app_ready() {
  local timeout_seconds="$1"
  local started_at
  local elapsed

  started_at="$(date +%s)"
  while true; do
    if app_ready; then
      elapsed="$(($(date +%s) - started_at))"
      printf 'app-servlet pinning ready after %ss (PID %s)\n' "$elapsed" "$app_process_pid"
      return 0
    fi

    if [[ -n "${app_pid:-}" ]] && ! kill -0 "$app_pid" >/dev/null 2>&1; then
      echo "app-servlet pinning Gradle process exited before the application became ready." >&2
      return 1
    fi

    elapsed="$(($(date +%s) - started_at))"
    if (( elapsed >= timeout_seconds )); then
      echo "Timed out waiting for app-servlet pinning after ${timeout_seconds}s." >&2
      return 1
    fi

    sleep 1
  done
}

discover_app_process_pid() {
  local discovered_pid

  if [[ -z "${app_log_abs:-}" || ! -f "$app_log_abs" ]]; then
    return 1
  fi

  discovered_pid="$(sed -n 's/.* with PID \([0-9][0-9]*\) .*/\1/p' "$app_log_abs" | tail -n 1)"
  if [[ -z "$discovered_pid" ]]; then
    return 1
  fi

  app_process_pid="$discovered_pid"
}

app_ready() {
  if [[ -z "${app_pid:-}" ]] || ! kill -0 "$app_pid" >/dev/null 2>&1; then
    return 1
  fi
  if ! discover_app_process_pid || ! kill -0 "$app_process_pid" >/dev/null 2>&1; then
    return 1
  fi
  if ! grep -q "Started ServletApplication" "$app_log_abs"; then
    return 1
  fi

  curl --silent --show-error --fail --output /dev/null "http://localhost:8080/actuator/health"
}

terminate_pid() {
  local pid="$1"
  local timeout_seconds="$2"
  local started_at

  if [[ -z "$pid" ]] || ! kill -0 "$pid" >/dev/null 2>&1; then
    return
  fi

  kill "$pid" >/dev/null 2>&1 || true
  started_at="$(date +%s)"
  while kill -0 "$pid" >/dev/null 2>&1; do
    if (( $(date +%s) - started_at >= timeout_seconds )); then
      kill -9 "$pid" >/dev/null 2>&1 || true
      return
    fi
    sleep 1
  done
}

stop_app() {
  discover_app_process_pid >/dev/null 2>&1 || true

  if [[ -n "${app_process_pid:-}" ]]; then
    terminate_pid "$app_process_pid" 15
    app_process_pid=""
  fi

  if [[ -n "${app_pid:-}" ]]; then
    terminate_pid "$app_pid" 5
    wait "$app_pid" >/dev/null 2>&1 || true
    app_pid=""
  fi
}

copy_jfr_artifacts() {
  local run_dir="$1"
  local jfr_source="$repo_root/app-servlet/build/pinning.jfr"
  local jfr_target="$run_dir/pinning.jfr"
  local events_target="$run_dir/jfr-events.txt"

  rm -f "$jfr_target" "$events_target"

  if [[ ! -s "$jfr_source" ]]; then
    printf 'JFR recording was not produced or is empty.\n' >"$events_target"
    return 1
  fi

  cp "$jfr_source" "$jfr_target"
  if ! jfr print --events jdk.VirtualThreadPinned "$jfr_target" >"$events_target" 2>&1; then
    return 1
  fi
}

count_pinned_events() {
  local events_file="$1"
  if [[ ! -f "$events_file" ]]; then
    printf ''
    return
  fi

  python3 - "$events_file" <<'PY'
import re
import sys
from pathlib import Path

text = Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace")
if "JFR recording was not produced" in text:
    print("")
    raise SystemExit(0)
print(len(re.findall(r"\bjdk\.VirtualThreadPinned\b", text)))
PY
}

update_pinning_summary() {
  local summary_abs="$1"
  local pinned_events="$2"

  python3 - "$summary_abs" "$pinned_events" <<'PY'
import json
import sys
from pathlib import Path

path = Path(sys.argv[1])
pinned = sys.argv[2]
if path.exists() and pinned:
    data = json.loads(path.read_text(encoding="utf-8"))
    data["virtualThreadPinnedEvents"] = int(pinned)
    path.write_text(json.dumps(data, indent=2), encoding="utf-8")
PY
}

write_metadata() {
  local run_dir="$1"
  local repeat_number="$2"
  local run_id="$3"
  local mode="$4"
  local metadata_abs="$run_dir/run-metadata.json"

  (
    cd "$repo_root"
    bash benchmark/results/write-run-metadata.sh \
      --scenario scenario-07-virtual-thread-pinning \
      --application app-servlet \
      --runtime jvm \
      --concurrency-model virtual \
      --profiles virtual,pinning \
      --compose-service local-gradle-bootRunPinningJfr \
      --cpu-limit host \
      --memory-limit host \
      --campaign-id "$campaign_id" \
      --run-id "$run_id" \
      --repeat "$repeat_number" \
      --tomcat-worker-threads none \
      --jdbc-pool-max-size none \
      --r2dbc-pool-max-size none \
      --reactive-server-io-worker-count none \
      --reactive-workload-scheduler-parallelism none \
      --upstream-transport none \
      --upstream-connect-timeout-ms none \
      --jvm-gc G1 \
      --jvm-java-tool-options "--enable-native-access=ALL-UNNAMED -XX:StartFlightRecording=filename=build/pinning.jfr,settings=profile,dumponexit=true" \
      --jvm-xms not-set \
      --jvm-xmx not-set \
      --jvm-runtime-base-image host-jdk \
      --native-build-strategy none \
      --native-builder-image none \
      --native-runtime-base-image none \
      --image-source local-jvm \
      --image-registry none \
      --image-tag none \
      --generator-mode pinning \
      --generator-warmup none \
      --generator-duration none \
      --generator-vus "$concurrency" \
      --generator-iterations "$invocations" \
      --generator-warmup-vus none \
      --generator-warmup-iterations none \
      --generator-max-duration none \
      --generator-warmup-max-duration none \
      --generator-env "MODE=$mode" \
      --generator-env "DELAY_MS=$delay_ms" \
      --generator-env "INVOCATIONS=$invocations" \
      --generator-env "CONCURRENCY=$concurrency" \
      --startup-result none \
      --k6-summary none \
      --steady-state-memory-summary none \
      --steady-state-memory-samples none \
      --notes "pinning-jfr-v2 mode=$mode delayMs=$delay_ms invocations=$invocations concurrency=$concurrency" \
      --out "$metadata_abs"
  )
}

run_pinning_load() {
  local mode="$1"
  local requests_abs="$2"
  local summary_abs="$3"
  local events_abs="$4"

  python3 - "$mode" "$delay_ms" "$invocations" "$concurrency" "$requests_abs" "$summary_abs" "$events_abs" <<'PY'
import concurrent.futures
import json
import statistics
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

mode = sys.argv[1]
delay_ms = int(sys.argv[2])
invocations = int(sys.argv[3])
concurrency = int(sys.argv[4])
requests_path = Path(sys.argv[5])
summary_path = Path(sys.argv[6])
events_path = Path(sys.argv[7])

url = "http://localhost:8080/pinning/test?" + urllib.parse.urlencode({"mode": mode, "delayMs": delay_ms})


def one_request(index: int) -> dict:
    started = time.perf_counter()
    status = None
    error = None
    body = ""
    try:
        with urllib.request.urlopen(url, timeout=30) as response:
            status = response.status
            body = response.read().decode("utf-8", errors="replace")
    except urllib.error.HTTPError as exc:
        status = exc.code
        error = str(exc)
        body = exc.read().decode("utf-8", errors="replace")
    except Exception as exc:  # noqa: BLE001 - this is a benchmark harness artifact.
        error = repr(exc)
    ended = time.perf_counter()
    return {
        "index": index,
        "status": status,
        "success": status is not None and 200 <= status < 300 and error is None,
        "latencyMs": (ended - started) * 1000,
        "error": error,
        "body": body,
    }


with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as executor:
    rows = list(executor.map(one_request, range(1, invocations + 1)))

latencies = [row["latencyMs"] for row in rows]
successes = sum(1 for row in rows if row["success"])
failures = len(rows) - successes

if events_path.exists():
    events_text = events_path.read_text(encoding="utf-8", errors="replace")
    pinned_events = events_text.count("jdk.VirtualThreadPinned")
else:
    pinned_events = None

summary = {
    "mode": mode,
    "delayMs": delay_ms,
    "invocations": invocations,
    "concurrency": concurrency,
    "successes": successes,
    "failures": failures,
    "latencyMs": {
        "average": statistics.fmean(latencies) if latencies else None,
        "median": statistics.median(latencies) if latencies else None,
        "min": min(latencies) if latencies else None,
        "max": max(latencies) if latencies else None,
    },
    "virtualThreadPinnedEvents": pinned_events,
}

requests_path.write_text(json.dumps(rows, indent=2), encoding="utf-8")
summary_path.write_text(json.dumps(summary, indent=2), encoding="utf-8")

if failures:
    raise SystemExit(f"{failures} pinning requests failed")
PY
}

run_repeat() {
  local mode="$1"
  local repeat_number="$2"
  local repeat_padded
  local run_id
  local run_dir
  local summary_abs
  local requests_abs
  local app_log_abs
  local ready_log_abs
  local events_abs
  local pinned_events

  repeat_padded="$(printf '%02d' "$repeat_number")"
  run_id="scenario-07-virtual-thread-pinning-servlet-virtual-jvm-${mode}-repeat-$repeat_padded"
  run_dir="$results_root_abs/$campaign_id/scenario-07-virtual-thread-pinning/servlet-virtual-jvm/$mode/repeat-$repeat_padded"
  summary_abs="$run_dir/pinning-summary.json"
  requests_abs="$run_dir/pinning-requests.json"
  app_log_abs="$run_dir/app.log"
  ready_log_abs="$run_dir/app-ready.log"
  events_abs="$run_dir/jfr-events.txt"

  if [[ -d "$run_dir" && -n "$(find "$run_dir" -mindepth 1 -maxdepth 1 -print -quit 2>/dev/null || true)" ]]; then
    echo "Run directory already exists and is not empty: $run_dir" >&2
    return 1
  fi
  mkdir -p "$run_dir"

  rm -f "$repo_root/app-servlet/build/pinning.jfr"
  write_metadata "$run_dir" "$repeat_number" "$run_id" "$mode"

  verbose_log "Starting pinning app for mode=$mode repeat=$repeat_number (log: $app_log_abs)"
  (
    cd "$repo_root"
    ./gradlew --no-daemon :app-servlet:bootRunPinningJfr >"$app_log_abs" 2>&1
  ) &
  app_pid="$!"
  app_process_pid=""
  trap stop_app EXIT INT TERM

  if ! wait_for_app_ready 120 >"$ready_log_abs" 2>&1; then
    stop_app
    return 1
  fi

  verbose_log "Running pinning load mode=$mode repeat=$repeat_number"
  if ! run_pinning_load "$mode" "$requests_abs" "$summary_abs" "$events_abs"; then
    stop_app
    copy_jfr_artifacts "$run_dir" || true
    pinned_events="$(count_pinned_events "$events_abs")"
    update_pinning_summary "$summary_abs" "$pinned_events"
    return 1
  fi

  stop_app
  if ! copy_jfr_artifacts "$run_dir"; then
    echo "Pinning run did not produce a readable JFR recording: $run_dir" >&2
    return 1
  fi
  pinned_events="$(count_pinned_events "$events_abs")"
  if [[ -z "$pinned_events" ]]; then
    echo "Pinning run did not produce a JFR event count: $run_dir" >&2
    return 1
  fi
  update_pinning_summary "$summary_abs" "$pinned_events"

  verbose_log "Pinning summary written to $summary_abs"
}

campaign_id="$(date +%F)-pinning"
results_root="results"
repeat_count="3"
delay_ms="100"
invocations="30"
concurrency="5"
verbose="false"
continue_on_error="false"
modes=()
app_pid=""
app_process_pid=""
app_log_abs=""

while (($# > 0)); do
  case "$1" in
    --campaign-id)
      campaign_id="$2"
      shift 2
      ;;
    --results-root)
      results_root="$2"
      shift 2
      ;;
    --repeat-count)
      repeat_count="$2"
      shift 2
      ;;
    --mode)
      add_mode "$2"
      shift 2
      ;;
    --delay-ms)
      delay_ms="$2"
      shift 2
      ;;
    --invocations)
      invocations="$2"
      shift 2
      ;;
    --concurrency)
      concurrency="$2"
      shift 2
      ;;
    --verbose)
      verbose="true"
      shift
      ;;
    --continue-on-error)
      continue_on_error="true"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown argument: $1" >&2
      usage
      exit 1
      ;;
  esac
done

if [[ "${#modes[@]}" -eq 0 ]]; then
  modes=(sync-bad sync-good native-pin)
fi

validate_positive_integer "--repeat-count" "$repeat_count"
validate_positive_integer "--delay-ms" "$delay_ms"
validate_positive_integer "--invocations" "$invocations"
validate_positive_integer "--concurrency" "$concurrency"

require_command curl
require_command jfr
require_command python3

if [[ "$results_root" = /* ]]; then
  results_root_abs="$results_root"
else
  results_root_abs="$repo_root/$results_root"
fi

failures=()
for mode in "${modes[@]}"; do
  for repeat_number in $(seq 1 "$repeat_count"); do
    if ! run_repeat "$mode" "$repeat_number"; then
      failures+=("${mode}:repeat-${repeat_number}")
      if [[ "$continue_on_error" != "true" ]]; then
        echo "Pinning campaign stopped after failure in $mode repeat $repeat_number." >&2
        exit 1
      fi
    fi
  done
done

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "Pinning campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "Pinning campaign finished successfully: $campaign_id"
