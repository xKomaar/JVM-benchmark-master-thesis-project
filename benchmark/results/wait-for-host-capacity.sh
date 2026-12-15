#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/wait-for-host-capacity.sh \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--timeout-seconds 900] \
    [--poll-seconds 5] \
    [--disk-path /path/to/repository] \
    [--label "scenario / variant / repeat"]

The guard waits until a Linux host has enough available memory, acceptable
one-minute load average, and enough free disk space before another benchmark
run starts. A threshold set to 0 disables the corresponding check.

On non-Linux hosts, or when /proc metrics are unavailable, the guard exits
successfully without blocking local development.
EOF
}

validate_non_negative_integer() {
  local name="$1"
  local value="$2"
  if ! [[ "$value" =~ ^[0-9]+$ ]] || ((value < 0)); then
    echo "$name must be a non-negative integer, got: $value" >&2
    exit 1
  fi
}

validate_non_negative_number() {
  local name="$1"
  local value="$2"
  if ! [[ "$value" =~ ^[0-9]+([.][0-9]+)?$ ]]; then
    echo "$name must be a non-negative number, got: $value" >&2
    exit 1
  fi
}

available_memory_mb() {
  awk '/^MemAvailable:/ { printf "%d\n", $2 / 1024; exit }' /proc/meminfo
}

load_average_1m() {
  awk '{ print $1 }' /proc/loadavg
}

cpu_count() {
  if command -v nproc >/dev/null 2>&1; then
    nproc
  else
    awk '/^processor[[:space:]]*:/ { count++ } END { print count + 0 }' /proc/cpuinfo
  fi
}

free_disk_mb() {
  df -Pm "$disk_path" | awk 'NR == 2 { print $4 }'
}

number_lte() {
  awk -v left="$1" -v right="$2" 'BEGIN { exit !(left <= right) }'
}

number_gte() {
  awk -v left="$1" -v right="$2" 'BEGIN { exit !(left >= right) }'
}

min_available_memory_mb="2500"
max_load_per_cpu="1.50"
min_free_disk_mb="2048"
timeout_seconds="900"
poll_seconds="5"
disk_path="."
label="benchmark run"

while (($# > 0)); do
  case "$1" in
    --min-available-memory-mb)
      min_available_memory_mb="$2"
      shift 2
      ;;
    --max-load-per-cpu)
      max_load_per_cpu="$2"
      shift 2
      ;;
    --min-free-disk-mb)
      min_free_disk_mb="$2"
      shift 2
      ;;
    --timeout-seconds)
      timeout_seconds="$2"
      shift 2
      ;;
    --poll-seconds)
      poll_seconds="$2"
      shift 2
      ;;
    --disk-path)
      disk_path="$2"
      shift 2
      ;;
    --label)
      label="$2"
      shift 2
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

validate_non_negative_integer "--min-available-memory-mb" "$min_available_memory_mb"
validate_non_negative_number "--max-load-per-cpu" "$max_load_per_cpu"
validate_non_negative_integer "--min-free-disk-mb" "$min_free_disk_mb"
validate_non_negative_integer "--timeout-seconds" "$timeout_seconds"
validate_non_negative_integer "--poll-seconds" "$poll_seconds"

if [[ "$(uname -s)" != "Linux" || ! -r /proc/meminfo || ! -r /proc/loadavg ]]; then
  echo "Host capacity guard skipped for $label: Linux /proc metrics are unavailable."
  exit 0
fi

if [[ ! -e "$disk_path" ]]; then
  echo "Disk path does not exist: $disk_path" >&2
  exit 1
fi

started_at="$(date +%s)"
last_status=""

while true; do
  memory_mb="$(available_memory_mb)"
  load_1m="$(load_average_1m)"
  cpus="$(cpu_count)"
  disk_mb="$(free_disk_mb)"

  if [[ -z "$memory_mb" || -z "$load_1m" || -z "$cpus" || "$cpus" == "0" || -z "$disk_mb" ]]; then
    echo "Unable to read host capacity metrics for $label." >&2
    exit 1
  fi

  max_load="$(awk -v per_cpu="$max_load_per_cpu" -v count="$cpus" 'BEGIN { printf "%.2f", per_cpu * count }')"
  memory_ok="true"
  load_ok="true"
  disk_ok="true"

  if [[ "$min_available_memory_mb" != "0" ]] && ! number_gte "$memory_mb" "$min_available_memory_mb"; then
    memory_ok="false"
  fi
  if [[ "$max_load_per_cpu" != "0" ]] && ! number_lte "$load_1m" "$max_load"; then
    load_ok="false"
  fi
  if [[ "$min_free_disk_mb" != "0" ]] && ! number_gte "$disk_mb" "$min_free_disk_mb"; then
    disk_ok="false"
  fi

  status="memory=${memory_mb}MB/${min_available_memory_mb}MB load=${load_1m}/${max_load} disk=${disk_mb}MB/${min_free_disk_mb}MB"
  if [[ "$memory_ok" == "true" && "$load_ok" == "true" && "$disk_ok" == "true" ]]; then
    echo "Host capacity ready for $label: $status"
    exit 0
  fi

  if [[ "$status" != "$last_status" ]]; then
    echo "Waiting for host capacity before $label: $status"
    last_status="$status"
  fi

  elapsed="$(( $(date +%s) - started_at ))"
  if (( elapsed >= timeout_seconds )); then
    echo "Timed out after ${timeout_seconds}s waiting for host capacity before $label: $status" >&2
    exit 1
  fi

  sleep "$poll_seconds"
done
