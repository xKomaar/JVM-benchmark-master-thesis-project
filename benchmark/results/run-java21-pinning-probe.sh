#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-java21-pinning-probe.sh \
    --java-home /path/to/jdk-21 \
    [--campaign-id 2026-06-05-1141-v2.0.1-pinning-java21] \
    [--results-root results/2026-06-05-1141-v2.0.1-results] \
    [--repeat-count 3] \
    [--mode sync-bad] \
    [--mode sync-good] \
    [--delay-ms 100] \
    [--invocations 30] \
    [--concurrency 5] \
    [--verbose] \
    [--continue-on-error]

This is a Java 21 legacy pinning probe for the synchronized + blocking wait
case. It intentionally does not run the Spring Boot application, because the
main project toolchain targets Java 25.

For each mode/repeat it writes:
  - pinning-summary.json
  - pinning-requests.json
  - pinning.jfr
  - jfr-events.txt
  - run-metadata.json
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

validate_non_negative_integer() {
  local name="$1"
  local value="$2"
  if ! [[ "$value" =~ ^[0-9]+$ ]]; then
    echo "$name must be a non-negative integer, got: $value" >&2
    exit 1
  fi
}

add_mode() {
  local mode="$1"
  case "$mode" in
    sync-bad|sync-good)
      modes+=("$mode")
      ;;
    *)
      echo "Unsupported --mode: $mode. Expected sync-bad or sync-good for the Java 21 probe." >&2
      exit 1
      ;;
  esac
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
  local java_version="$5"
  local metadata_abs="$run_dir/run-metadata.json"

  (
    cd "$repo_root"
    bash benchmark/results/write-run-metadata.sh \
      --scenario scenario-07-virtual-thread-pinning \
      --application java21-pinning-probe \
      --runtime jvm \
      --concurrency-model virtual \
      --profiles java21-legacy,pinning \
      --compose-service local-java21-pinning-probe \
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
      --jvm-gc default \
      --jvm-java-tool-options "-XX:StartFlightRecording=filename=pinning.jfr,settings=profile,dumponexit=true" \
      --jvm-xms not-set \
      --jvm-xmx not-set \
      --jvm-runtime-base-image "host-jdk21" \
      --native-build-strategy none \
      --native-builder-image none \
      --native-runtime-base-image none \
      --image-source local-jvm \
      --image-registry none \
      --image-tag none \
      --generator-mode pinning-java21-probe \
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
      --generator-env "JAVA_VERSION=$java_version" \
      --startup-result none \
      --k6-summary none \
      --steady-state-memory-summary none \
      --steady-state-memory-samples none \
      --notes "pinning-java21-legacy mode=$mode delayMs=$delay_ms invocations=$invocations concurrency=$concurrency java=$java_version" \
      --out "$metadata_abs"
  )
}

compile_probe() {
  mkdir -p "$classes_dir"
  "$javac_bin" --release 21 -d "$classes_dir" "$repo_root/benchmark/pinning/Java21PinningProbe.java"
}

run_repeat() {
  local mode="$1"
  local repeat_number="$2"
  local repeat_padded
  local run_id
  local run_dir
  local summary_abs
  local requests_abs
  local events_abs
  local jfr_abs
  local pinned_events

  repeat_padded="$(printf '%02d' "$repeat_number")"
  run_id="scenario-07-virtual-thread-pinning-java21-pinning-probe-virtual-jvm-${mode}-repeat-$repeat_padded"
  run_dir="$results_root_abs/$campaign_id/scenario-07-virtual-thread-pinning/java21-pinning-probe-virtual-jvm/$mode/repeat-$repeat_padded"
  summary_abs="$run_dir/pinning-summary.json"
  requests_abs="$run_dir/pinning-requests.json"
  events_abs="$run_dir/jfr-events.txt"
  jfr_abs="$run_dir/pinning.jfr"

  if [[ -d "$run_dir" && -n "$(find "$run_dir" -mindepth 1 -maxdepth 1 -print -quit 2>/dev/null || true)" ]]; then
    echo "Run directory already exists and is not empty: $run_dir" >&2
    return 1
  fi
  mkdir -p "$run_dir"

  write_metadata "$run_dir" "$repeat_number" "$run_id" "$mode" "$java_version"

  verbose_log "Running Java 21 pinning probe mode=$mode repeat=$repeat_number"
  (
    cd "$run_dir"
    "$java_bin" \
      "-XX:StartFlightRecording=filename=$jfr_abs,settings=profile,dumponexit=true" \
      -cp "$classes_dir" \
      Java21PinningProbe \
      --mode "$mode" \
      --delay-ms "$delay_ms" \
      --invocations "$invocations" \
      --concurrency "$concurrency" \
      --requests-out "$requests_abs" \
      --summary-out "$summary_abs"
  )

  if [[ ! -s "$jfr_abs" ]]; then
    printf 'JFR recording was not produced or is empty.\n' >"$events_abs"
    return 1
  fi
  if ! "$jfr_bin" print --events jdk.VirtualThreadPinned "$jfr_abs" >"$events_abs" 2>&1; then
    return 1
  fi

  pinned_events="$(count_pinned_events "$events_abs")"
  if [[ -z "$pinned_events" ]]; then
    echo "Pinning probe did not produce a JFR event count: $run_dir" >&2
    return 1
  fi
  update_pinning_summary "$summary_abs" "$pinned_events"

  verbose_log "Java 21 pinning summary written to $summary_abs"
}

campaign_id="$(date +%F)-pinning-java21"
results_root="results"
repeat_count="3"
delay_ms="100"
invocations="30"
concurrency="5"
verbose="false"
continue_on_error="false"
java_home="${JAVA21_HOME:-}"
modes=()

while (($# > 0)); do
  case "$1" in
    --java-home)
      java_home="$2"
      shift 2
      ;;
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
  modes=(sync-bad sync-good)
fi

validate_positive_integer "--repeat-count" "$repeat_count"
validate_non_negative_integer "--delay-ms" "$delay_ms"
validate_positive_integer "--invocations" "$invocations"
validate_positive_integer "--concurrency" "$concurrency"

if [[ -z "$java_home" ]]; then
  echo "Missing --java-home or JAVA21_HOME. Point it at a JDK 21 installation." >&2
  exit 1
fi

java_bin="$java_home/bin/java"
javac_bin="$java_home/bin/javac"
jfr_bin="$java_home/bin/jfr"

if [[ ! -x "$java_bin" || ! -x "$javac_bin" || ! -x "$jfr_bin" ]]; then
  echo "--java-home must point to a full JDK 21 with java, javac and jfr: $java_home" >&2
  exit 1
fi

require_command python3

java_version="$("$java_bin" -version 2>&1 | head -n 1)"
if [[ "$java_version" != *'"21"'* && "$java_version" != *'"21.'* ]]; then
  echo "Expected JDK 21, got: $java_version" >&2
  exit 1
fi

if [[ "$results_root" = /* ]]; then
  results_root_abs="$results_root"
else
  results_root_abs="$repo_root/$results_root"
fi

classes_dir="$repo_root/build/java21-pinning-probe/classes"
compile_probe

failures=()
for mode in "${modes[@]}"; do
  for repeat_number in $(seq 1 "$repeat_count"); do
    if ! run_repeat "$mode" "$repeat_number"; then
      failures+=("${mode}:repeat-${repeat_number}")
      if [[ "$continue_on_error" != "true" ]]; then
        echo "Java 21 pinning probe stopped after failure in $mode repeat $repeat_number." >&2
        exit 1
      fi
    fi
  done
done

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "Java 21 pinning probe finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi
