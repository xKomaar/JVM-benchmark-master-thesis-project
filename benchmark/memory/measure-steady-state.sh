#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/memory/measure-steady-state.sh \
    --rss-container thesis-app-servlet-platform \
    [--sample-interval-ms 1000] \
    [--warmup-seconds 15] \
    [--cwd /path/to/project] \
    --samples-out results/.../memory-samples.csv \
    --summary-out results/.../memory-summary.json \
    [--command-log-out results/.../k6.log] \
    -- <command...>

  bash benchmark/memory/measure-steady-state.sh \
    --pid 12345 \
    [--sample-interval-ms 1000] \
    [--warmup-seconds 15] \
    [--cwd /path/to/project] \
    --samples-out results/.../memory-samples.csv \
    --summary-out results/.../memory-summary.json \
    [--command-log-out results/.../command.log] \
    -- <command...>

Examples:
  bash benchmark/memory/measure-steady-state.sh \
    --rss-container thesis-app-servlet-platform \
    --warmup-seconds 15 \
    --samples-out results/example/memory-samples.csv \
    --summary-out results/example/memory-summary.json \
    --command-log-out results/example/k6.log \
    -- k6 run --summary-export results/example/k6-summary.json benchmark/k6/scenario-02-db-io.js

  bash benchmark/memory/measure-steady-state.sh \
    --pid 12345 \
    --warmup-seconds 10 \
    --samples-out results/example/memory-samples.csv \
    --summary-out results/example/memory-summary.json \
    --command-log-out results/example/local-command.log \
    -- curl --silent http://localhost:8080/actuator/health

Notes:
  - Exactly one measurement target must be selected: --rss-container or --pid.
  - Samples collected before warmup completes are marked as phase=warmup.
  - Summary statistics are calculated only from phase=measure samples.
  - The harness samples both RSS and CPU percentage with one target query.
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

now_iso() {
  python3 - <<'PY'
from datetime import datetime

print(datetime.now().astimezone().isoformat(timespec="seconds"))
PY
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

parse_cpu_percent() {
  python3 - "$1" <<'PY'
import re
import sys

value = sys.argv[1].strip()
if not value:
    print("")
    raise SystemExit(0)

match = re.fullmatch(r'([0-9]+(?:\.[0-9]+)?)%?', value)
print(match.group(1) if match else "")
PY
}

docker_sample() {
  local raw mem_usage cpu_usage rss_kb cpu_percent

  raw="$(docker stats --no-stream --format '{{.MemUsage}}|{{.CPUPerc}}' "$rss_container" 2>/dev/null | head -n 1 || true)"
  mem_usage="${raw%%|*}"
  cpu_usage=""
  if [[ "$raw" == *"|"* ]]; then
    cpu_usage="${raw#*|}"
  fi
  mem_usage="${mem_usage%%/*}"
  rss_kb="$(parse_memory_usage_kb "$mem_usage")"
  cpu_percent="$(parse_cpu_percent "$cpu_usage")"
  printf '%s,%s\n' "$rss_kb" "$cpu_percent"
}

pid_sample() {
  local raw rss_kb cpu_percent

  raw="$(ps -o rss= -o %cpu= -p "$target_pid" 2>/dev/null | head -n 1 || true)"
  rss_kb="$(awk '{ print $1 }' <<<"$raw")"
  cpu_percent="$(awk '{ print $2 }' <<<"$raw")"
  printf '%s,%s\n' "$rss_kb" "$cpu_percent"
}

measure_sample() {
  if [[ -n "$rss_container" ]]; then
    docker_sample
    return
  fi

  pid_sample
}

write_summary() {
  SUMMARY_SAMPLES_CSV="$samples_tmp" \
  SUMMARY_OUT="$summary_out" \
  SUMMARY_COMMAND_JSON="$(command_json "${command_args[@]}")" \
  SUMMARY_MEASUREMENT_MODE="$measurement_mode" \
  SUMMARY_CONTAINER_NAME="$rss_container" \
  SUMMARY_PID="$target_pid" \
  SUMMARY_INTERVAL_MS="$sample_interval_ms" \
  SUMMARY_WARMUP_SECONDS="$warmup_seconds" \
  SUMMARY_CWD="$working_dir" \
  SUMMARY_COMMAND_LOG="$command_log_out" \
  SUMMARY_COMMAND_EXIT_CODE="$command_exit_code" \
  SUMMARY_STARTED_AT="$started_at_iso" \
  SUMMARY_FINISHED_AT="$finished_at_iso" \
  SUMMARY_DURATION_MS="$total_duration_ms" \
  SUMMARY_SAMPLES_OUT="$samples_out" \
  python3 - <<'PY'
import csv
import json
import math
import os


def percentile(values, percent):
    if not values:
        return None
    ordered = sorted(values)
    index = max(0, math.ceil((percent / 100) * len(ordered)) - 1)
    return ordered[index]


all_samples = []
measure_rss_samples = []
measure_cpu_samples = []

with open(os.environ["SUMMARY_SAMPLES_CSV"], newline="", encoding="utf-8") as handle:
    reader = csv.DictReader(handle)
    for row in reader:
        rss_value = row["rssKb"].strip()
        cpu_value = row.get("cpuPercent", "").strip()
        sample = {
            "timestamp": row["timestamp"],
            "elapsedMs": int(row["elapsedMs"]),
            "phase": row["phase"],
            "rssKb": int(rss_value) if rss_value else None,
            "cpuPercent": float(cpu_value) if cpu_value else None,
        }
        all_samples.append(sample)
        if sample["phase"] == "measure" and sample["rssKb"] is not None:
            measure_rss_samples.append(sample["rssKb"])
        if sample["phase"] == "measure" and sample["cpuPercent"] is not None:
            measure_cpu_samples.append(sample["cpuPercent"])

def stats(values):
    if not values:
        return None
    return {
        "min": min(values),
        "max": max(values),
        "average": round(sum(values) / len(values), 2),
        "p50": percentile(values, 50),
        "p95": percentile(values, 95),
    }

payload = {
    "measurementMode": os.environ["SUMMARY_MEASUREMENT_MODE"],
    "containerName": os.environ["SUMMARY_CONTAINER_NAME"] or None,
    "pid": int(os.environ["SUMMARY_PID"]) if os.environ["SUMMARY_PID"] else None,
    "sampleIntervalMs": int(os.environ["SUMMARY_INTERVAL_MS"]),
    "warmupSeconds": int(os.environ["SUMMARY_WARMUP_SECONDS"]),
    "cwd": os.environ["SUMMARY_CWD"] or None,
    "command": json.loads(os.environ["SUMMARY_COMMAND_JSON"]),
    "commandLog": os.environ["SUMMARY_COMMAND_LOG"] or None,
    "commandExitCode": int(os.environ["SUMMARY_COMMAND_EXIT_CODE"]),
    "startedAt": os.environ["SUMMARY_STARTED_AT"],
    "finishedAt": os.environ["SUMMARY_FINISHED_AT"],
    "totalDurationMs": int(os.environ["SUMMARY_DURATION_MS"]),
    "samplesCsv": os.environ["SUMMARY_SAMPLES_OUT"],
    "sampleCountTotal": len(all_samples),
    "sampleCountMeasured": len(measure_rss_samples),
    "cpuSampleCountMeasured": len(measure_cpu_samples),
    "rssKb": stats(measure_rss_samples),
    "cpuPercent": stats(measure_cpu_samples),
}

with open(os.environ["SUMMARY_OUT"], "w", encoding="utf-8") as handle:
    json.dump(payload, handle, indent=2)
    handle.write("\n")

print(len(measure_rss_samples))
PY
}

cleanup() {
  if [[ -n "${command_pid:-}" ]] && kill -0 "$command_pid" >/dev/null 2>&1; then
    kill "$command_pid" >/dev/null 2>&1 || true
    wait "$command_pid" >/dev/null 2>&1 || true
  fi

  if [[ -n "${samples_tmp:-}" && -f "$samples_tmp" ]]; then
    rm -f "$samples_tmp"
  fi
}

require_command python3

measurement_mode=""
rss_container=""
target_pid=""
sample_interval_ms=1000
warmup_seconds=15
working_dir=""
samples_out=""
summary_out=""
command_log_out=""
command_args=()

while (($# > 0)); do
  case "$1" in
    --rss-container)
      rss_container="$2"
      shift 2
      ;;
    --pid)
      target_pid="$2"
      shift 2
      ;;
    --sample-interval-ms)
      sample_interval_ms="$2"
      shift 2
      ;;
    --warmup-seconds)
      warmup_seconds="$2"
      shift 2
      ;;
    --cwd)
      working_dir="$2"
      shift 2
      ;;
    --samples-out)
      samples_out="$2"
      shift 2
      ;;
    --summary-out)
      summary_out="$2"
      shift 2
      ;;
    --command-log-out)
      command_log_out="$2"
      shift 2
      ;;
    --)
      shift
      command_args=("$@")
      break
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

if [[ -z "$samples_out" || -z "$summary_out" || "${#command_args[@]}" -eq 0 ]]; then
  usage
  exit 1
fi

if [[ -n "$rss_container" && -n "$target_pid" ]]; then
  echo "Choose exactly one measurement target: --rss-container or --pid." >&2
  exit 1
fi

if [[ -z "$rss_container" && -z "$target_pid" ]]; then
  echo "Missing measurement target. Use --rss-container or --pid." >&2
  exit 1
fi

if ! [[ "$sample_interval_ms" =~ ^[0-9]+$ ]] || ((sample_interval_ms <= 0)); then
  echo "--sample-interval-ms must be a positive integer." >&2
  exit 1
fi

if ! [[ "$warmup_seconds" =~ ^[0-9]+$ ]] || ((warmup_seconds < 0)); then
  echo "--warmup-seconds must be a non-negative integer." >&2
  exit 1
fi

if [[ -n "$rss_container" ]]; then
  require_command docker
  measurement_mode="container"
else
  measurement_mode="pid"
fi

mkdir -p "$(dirname "$samples_out")" "$(dirname "$summary_out")"
if [[ -n "$command_log_out" ]]; then
  mkdir -p "$(dirname "$command_log_out")"
fi

samples_tmp="$(mktemp)"
printf 'timestamp,elapsedMs,phase,rssKb,cpuPercent\n' >"$samples_tmp"

trap cleanup EXIT INT TERM

started_at_iso="$(now_iso)"
start_ms="$(now_ms)"

if [[ -n "$command_log_out" ]]; then
  if [[ -n "$working_dir" ]]; then
    (
      cd "$working_dir"
      "${command_args[@]}"
    ) >"$command_log_out" 2>&1 &
  else
    "${command_args[@]}" >"$command_log_out" 2>&1 &
  fi
else
  if [[ -n "$working_dir" ]]; then
    (
      cd "$working_dir"
      "${command_args[@]}"
    ) &
  else
    "${command_args[@]}" &
  fi
fi
command_pid=$!

while kill -0 "$command_pid" >/dev/null 2>&1; do
  elapsed_ms="$(( $(now_ms) - start_ms ))"
  phase="warmup"
  if (( elapsed_ms >= warmup_seconds * 1000 )); then
    phase="measure"
  fi

  sample="$(measure_sample)"
  rss_kb="${sample%%,*}"
  cpu_percent="${sample#*,}"
  printf '%s,%s,%s,%s,%s\n' "$(now_iso)" "$elapsed_ms" "$phase" "$rss_kb" "$cpu_percent" >>"$samples_tmp"
  sleep_ms "$sample_interval_ms"
done

command_exit_code=0
if ! wait "$command_pid"; then
  command_exit_code=$?
fi
command_pid=""

finished_at_iso="$(now_iso)"
total_duration_ms="$(( $(now_ms) - start_ms ))"

cp "$samples_tmp" "$samples_out"
measured_sample_count="$(write_summary)"

if (( command_exit_code != 0 )); then
  echo "Measured command failed with exit code $command_exit_code." >&2
  exit "$command_exit_code"
fi

if ! [[ "$measured_sample_count" =~ ^[0-9]+$ ]] || (( measured_sample_count == 0 )); then
  echo "No steady-state memory samples were collected after warmup." >&2
  exit 1
fi
