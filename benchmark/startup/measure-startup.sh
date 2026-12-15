#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/startup/measure-startup.sh \
    --url http://localhost:8080 \
    [--ready-path /actuator/health] \
    [--first-request-path /health/ready] \
    [--allow-build-tool-command] \
    [--detached] \
    [--rss-container thesis-app-servlet-platform-clean-native] \
    [--poll-interval-ms 100] \
    [--timeout-seconds 120] \
    [--cwd /path/to/project] \
    [--out results/startup.json] \
    [--cleanup-command "docker compose stop app"] \
    -- <command...>

Example:
  bash benchmark/startup/measure-startup.sh \
    --url http://localhost:8080 \
    --cwd /Users/michal/IdeaProjects/thesis-bench \
    --out results/servlet-platform-startup.json \
    -- java -jar app-servlet/build/libs/app-servlet-0.0.1-SNAPSHOT.jar --spring.profiles.active=platform

  bash benchmark/startup/measure-startup.sh \
    --url http://localhost:8080 \
    --detached \
    --rss-container thesis-app-servlet-platform-clean-native \
    --cleanup-command "docker compose -f compose.yaml -f compose.benchmark.yaml stop app-servlet-platform-clean-native" \
    -- docker compose -f compose.yaml -f compose.benchmark.yaml --profile bench-servlet-platform-clean-native up -d app-servlet-platform-clean-native
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

now_ms() {
  python3 -c 'import time; print(int(time.time() * 1000))'
}

sleep_ms() {
  python3 - "$1" <<'PY'
import sys
import time

time.sleep(int(sys.argv[1]) / 1000)
PY
}

command_json() {
  printf '%s\n' "$@" | python3 -c 'import json, sys; print(json.dumps([line.rstrip("\n") for line in sys.stdin]))'
}

parse_memory_usage_kb() {
  python3 - "$1" <<'PY'
import re
import sys

value = sys.argv[1].strip()
if not value:
    print("")
    raise SystemExit(0)

match = re.fullmatch(r'([0-9]+(?:\.[0-9]+)?)\s*([A-Za-z]+)', value)
if not match:
    print("")
    raise SystemExit(0)

amount = float(match.group(1))
unit = match.group(2).lower()
factors = {
    "b": 1 / 1024,
    "kb": 1,
    "kib": 1,
    "mb": 1000,
    "mib": 1024,
    "gb": 1000 * 1000,
    "gib": 1024 * 1024,
}
factor = factors.get(unit)
if factor is None:
    print("")
else:
    print(int(amount * factor))
PY
}

docker_rss_kb() {
  local mem_usage

  mem_usage="$(docker stats --no-stream --format '{{.MemUsage}}' "$rss_container" 2>/dev/null | head -n 1 | cut -d/ -f1 | xargs || true)"
  parse_memory_usage_kb "$mem_usage"
}

container_has_exited() {
  local state

  state="$(docker inspect --format '{{.State.Status}}' "$rss_container" 2>/dev/null || true)"
  [[ "$state" == "exited" || "$state" == "dead" ]]
}

run_cleanup_command() {
  if [[ -z "$cleanup_command" ]]; then
    return 0
  fi

  if [[ -n "$working_dir" ]]; then
    (
      cd "$working_dir"
      bash -lc "$cleanup_command"
    ) >/dev/null 2>&1 || true
  else
    bash -lc "$cleanup_command" >/dev/null 2>&1 || true
  fi
}

write_result() {
  local target="$1"
  local payload

  payload="$(python3 - <<'PY'
import json
import os

result = {
    "baseUrl": os.environ["RESULT_BASE_URL"],
    "readyPath": os.environ["RESULT_READY_PATH"],
    "firstRequestPath": os.environ["RESULT_FIRST_REQUEST_PATH"],
    "cwd": os.environ["RESULT_CWD"] or None,
    "command": json.loads(os.environ["RESULT_COMMAND_JSON"]),
    "measurementMode": os.environ["RESULT_MEASUREMENT_MODE"],
    "detached": os.environ["RESULT_DETACHED"] == "true",
    "rssSource": os.environ["RESULT_RSS_SOURCE"],
    "containerName": os.environ["RESULT_CONTAINER_NAME"] or None,
    "cleanupCommand": os.environ["RESULT_CLEANUP_COMMAND"] or None,
    "pollIntervalMs": int(os.environ["RESULT_POLL_INTERVAL_MS"]),
    "timeoutSeconds": int(os.environ["RESULT_TIMEOUT_SECONDS"]),
    "startupMsUntilReady": int(os.environ["RESULT_READY_MS"]),
    "startupMsUntilFirstRequest": int(os.environ["RESULT_FIRST_REQUEST_MS"]),
    "firstRequestLatencyMs": int(os.environ["RESULT_FIRST_REQUEST_LATENCY_MS"]),
    "rssKbAfterFirstRequest": (
        int(os.environ["RESULT_RSS_KB"])
        if os.environ["RESULT_RSS_KB"]
        else None
    ),
}

print(json.dumps(result, indent=2))
PY
)"

  if [[ -n "$target" ]]; then
    mkdir -p "$(dirname "$target")"
    printf '%s\n' "$payload" >"$target"
  else
    printf '%s\n' "$payload"
  fi
}

ready_request() {
  curl --silent --show-error --output /dev/null --fail \
    "${base_url}${ready_path}"
}

first_request() {
  curl --silent --show-error --output /dev/null --fail \
    "${base_url}${first_request_path}"
}

cleanup() {
  if [[ -n "${app_pid:-}" ]] && kill -0 "$app_pid" >/dev/null 2>&1; then
    kill "$app_pid" >/dev/null 2>&1 || true
    wait "$app_pid" >/dev/null 2>&1 || true
  fi

  run_cleanup_command
}

require_command curl
require_command python3

base_url=""
ready_path="/actuator/health"
first_request_path="/health/ready"
detached_startup="false"
rss_container=""
poll_interval_ms=100
timeout_seconds=120
working_dir=""
output_path=""
cleanup_command=""
allow_build_tool_command="false"
command_args=()

while (($# > 0)); do
  case "$1" in
    --url)
      base_url="$2"
      shift 2
      ;;
    --ready-path)
      ready_path="$2"
      shift 2
      ;;
    --first-request-path)
      first_request_path="$2"
      shift 2
      ;;
    --allow-build-tool-command)
      allow_build_tool_command="true"
      shift
      ;;
    --detached)
      detached_startup="true"
      shift
      ;;
    --rss-container)
      rss_container="$2"
      shift 2
      ;;
    --poll-interval-ms)
      poll_interval_ms="$2"
      shift 2
      ;;
    --timeout-seconds)
      timeout_seconds="$2"
      shift 2
      ;;
    --cwd)
      working_dir="$2"
      shift 2
      ;;
    --out)
      output_path="$2"
      shift 2
      ;;
    --cleanup-command)
      cleanup_command="$2"
      shift 2
      ;;
    --)
      shift
      command_args=("$@")
      break
      ;;
    *)
      usage
      exit 1
      ;;
  esac
done

if [[ -z "$base_url" || "${#command_args[@]}" -eq 0 ]]; then
  usage
  exit 1
fi

command_basename="$(basename "${command_args[0]}")"
if [[ "$allow_build_tool_command" != "true" ]] && [[ "$command_basename" == "gradle" || "$command_basename" == "gradlew" || "$command_basename" == "mvn" || "$command_basename" == "mvnw" ]]; then
  echo "Refusing to measure startup through build tooling ($command_basename)." >&2
  echo "Build the artifact first and measure 'java -jar ...' or use detached Compose runtime." >&2
  echo "Pass --allow-build-tool-command only if you intentionally want wrapper-inclusive timings." >&2
  exit 1
fi

if [[ "$detached_startup" == "true" && -z "$rss_container" ]]; then
  echo "--detached requires --rss-container so the harness can measure container memory." >&2
  exit 1
fi

if [[ -n "$rss_container" ]]; then
  require_command docker
fi

trap cleanup EXIT

start_ms="$(now_ms)"

if [[ "$detached_startup" == "true" ]]; then
  if [[ -n "$working_dir" ]]; then
    (
      cd "$working_dir"
      "${command_args[@]}" 1>&2 2>&2
    )
  else
    "${command_args[@]}" 1>&2 2>&2
  fi
else
  (
    if [[ -n "$working_dir" ]]; then
      cd "$working_dir"
    fi
    exec "${command_args[@]}" 1>&2 2>&2
  ) &
  app_pid="$!"
fi

deadline_ms="$((start_ms + timeout_seconds * 1000))"

while true; do
  if [[ "$detached_startup" != "true" ]] && ! kill -0 "$app_pid" >/dev/null 2>&1; then
    wait "$app_pid" || true
    echo "Measured process exited before readiness was reached." >&2
    exit 1
  fi

  if [[ "$detached_startup" == "true" && -n "$rss_container" ]] && container_has_exited; then
    echo "Measured container exited before readiness was reached: $rss_container" >&2
    exit 1
  fi

  if ready_request >/dev/null 2>&1; then
    ready_at_ms="$(now_ms)"
    break
  fi

  current_ms="$(now_ms)"
  if (( current_ms >= deadline_ms )); then
    echo "Timed out while waiting for readiness at ${base_url}${ready_path}" >&2
    exit 1
  fi

  sleep_ms "$poll_interval_ms"
done

first_request_started_ms="$(now_ms)"
first_request
first_request_completed_ms="$(now_ms)"

if [[ -n "$rss_container" ]]; then
  rss_kb="$(docker_rss_kb)"
  rss_source="docker-stats"
else
  rss_kb="$(ps -o rss= -p "$app_pid" | tr -d ' ' || true)"
  rss_source="ps"
fi

if [[ "$detached_startup" == "true" ]]; then
  measurement_mode="detached"
else
  measurement_mode="process"
fi

ready_ms="$((ready_at_ms - start_ms))"
first_request_ms="$((first_request_completed_ms - start_ms))"
first_request_latency_ms="$((first_request_completed_ms - first_request_started_ms))"

RESULT_BASE_URL="$base_url" \
RESULT_READY_PATH="$ready_path" \
RESULT_FIRST_REQUEST_PATH="$first_request_path" \
RESULT_CWD="$working_dir" \
RESULT_COMMAND_JSON="$(command_json "${command_args[@]}")" \
RESULT_MEASUREMENT_MODE="$measurement_mode" \
RESULT_DETACHED="$detached_startup" \
RESULT_RSS_SOURCE="$rss_source" \
RESULT_CONTAINER_NAME="$rss_container" \
RESULT_CLEANUP_COMMAND="$cleanup_command" \
RESULT_POLL_INTERVAL_MS="$poll_interval_ms" \
RESULT_TIMEOUT_SECONDS="$timeout_seconds" \
RESULT_READY_MS="$ready_ms" \
RESULT_FIRST_REQUEST_MS="$first_request_ms" \
RESULT_FIRST_REQUEST_LATENCY_MS="$first_request_latency_ms" \
RESULT_RSS_KB="$rss_kb" \
write_result "$output_path"
