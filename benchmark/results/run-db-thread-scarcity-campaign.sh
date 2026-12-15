#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-db-thread-scarcity-campaign.sh \
    [--campaign-id 2026-05-03-db-thread-scarcity] \
    [--results-root results] \
    [--registry-images] \
    [--skip-calibration] \
    [--repeat-count 3] \
    [--db-pool-size 20] \
    [--tomcat-worker-threads 10] \
    [--vus 50] \
    [--cooldown-seconds 10] \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--capacity-timeout-seconds 900] \
    [--verbose] \
    [--continue-on-error]

The script runs a scenario-02 DB I/O control campaign:
  - six canonical variants
  - DELAY_MS=50
  - DB pool fixed to 20 for servlet and reactive variants
  - platform servlet Tomcat request workers fixed to 10
  - 50 measured VUs by default
  - calibration preflight with one repeat and no memory harness
  - measured campaign with 3 repeats by default

This campaign intentionally stresses blocking DB waits under platform thread
scarcity without increasing PostgreSQL pools beyond a small-VPS-friendly size.
EOF
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

verbose_log() {
  if [[ "${verbose:-false}" == "true" ]]; then
    printf '[%s] %s\n' "$(date '+%H:%M:%S')" "$*"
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

validate_registry_image_tag() {
  if [[ "$registry_images" != "true" ]]; then
    return 0
  fi
  if [[ -z "${IMAGE_TAG:-}" ]]; then
    echo "--registry-images requires IMAGE_TAG, e.g. IMAGE_TAG=v0.3.0." >&2
    exit 1
  fi
  if [[ "$IMAGE_TAG" == "latest" ]]; then
    echo "--registry-images does not allow IMAGE_TAG=latest; use a release tag, e.g. v0.3.0." >&2
    exit 1
  fi
  if [[ ! "$IMAGE_TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "--registry-images requires IMAGE_TAG in vMAJOR.MINOR.PATCH format, got: $IMAGE_TAG" >&2
    exit 1
  fi
}

run_matrix() {
  local step_name="$1"
  local campaign_id_for_step="$2"
  local step_repeat_count="$3"
  local build_for_step="$4"
  local note="$5"

  local args=(
    bash benchmark/results/run-campaign.sh
    --campaign-id "$campaign_id_for_step"
    --results-root "$results_root"
    --repeat-count "$step_repeat_count"
    --verbose
    --notes "$note"
    --scenario scenario-02-db-io
    --warmup-seconds 20
    --test-seconds 90
    --warmup-vus 10
    --vus "$load_vus"
    --env "DELAY_MS=$delay_ms"
    --variant servlet-platform-jvm
    --variant servlet-platform-native
    --variant servlet-virtual-jvm
    --variant servlet-virtual-native
    --variant reactive-jvm
    --variant reactive-native
  )

  args+=("${capacity_args[@]}")

  if [[ "$registry_images" == "true" ]]; then
    args+=(--registry-images)
  elif [[ "$build_for_step" == "true" ]]; then
    args+=(--build)
  fi

  if [[ "$continue_on_error" == "true" ]]; then
    args+=(--continue-on-error)
  fi

  if [[ "$step_name" == *":calibration" ]]; then
    args+=(--skip-memory)
  fi

  if [[ "$verbose" != "true" ]]; then
    local filtered_args=()
    local arg
    for arg in "${args[@]}"; do
      if [[ "$arg" != "--verbose" ]]; then
        filtered_args+=("$arg")
      fi
    done
    args=("${filtered_args[@]}")
  fi

  verbose_log "Running step $step_name"
  if ! (
    cd "$repo_root"
    export SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE="$db_pool_size"
    export SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE="$db_pool_size"
    export SPRING_R2DBC_POOL_MAX_SIZE="$db_pool_size"
    export SPRING_R2DBC_POOL_INITIAL_SIZE="$db_pool_size"
    export SERVER_TOMCAT_THREADS_MAX="$tomcat_worker_threads"
    export SERVER_TOMCAT_THREADS_MIN_SPARE="$tomcat_worker_threads"
    "${args[@]}"
  ); then
    failures+=("$step_name")
    if [[ "$continue_on_error" != "true" ]]; then
      echo "DB thread-scarcity campaign stopped after failure in step $step_name." >&2
      exit 1
    fi
  fi
}

campaign_id="$(date +%F)-db-thread-scarcity"
results_root="results"
continue_on_error="false"
verbose="false"
registry_images="false"
skip_calibration="false"
repeat_count="3"
db_pool_size="20"
tomcat_worker_threads="10"
load_vus="50"
delay_ms="50"
cooldown_seconds="0"
min_available_memory_mb="0"
max_load_per_cpu="0"
min_free_disk_mb="0"
capacity_timeout_seconds="900"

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
    --registry-images)
      registry_images="true"
      shift
      ;;
    --skip-calibration)
      skip_calibration="true"
      shift
      ;;
    --repeat-count)
      repeat_count="$2"
      shift 2
      ;;
    --db-pool-size)
      db_pool_size="$2"
      shift 2
      ;;
    --tomcat-worker-threads)
      tomcat_worker_threads="$2"
      shift 2
      ;;
    --vus)
      load_vus="$2"
      shift 2
      ;;
    --cooldown-seconds)
      cooldown_seconds="$2"
      shift 2
      ;;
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
    --capacity-timeout-seconds)
      capacity_timeout_seconds="$2"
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

validate_registry_image_tag
capacity_args=(
  --cooldown-seconds "$cooldown_seconds"
  --min-available-memory-mb "$min_available_memory_mb"
  --max-load-per-cpu "$max_load_per_cpu"
  --min-free-disk-mb "$min_free_disk_mb"
  --capacity-timeout-seconds "$capacity_timeout_seconds"
)
validate_positive_integer "--repeat-count" "$repeat_count"
validate_positive_integer "--db-pool-size" "$db_pool_size"
validate_positive_integer "--tomcat-worker-threads" "$tomcat_worker_threads"
validate_positive_integer "--vus" "$load_vus"
validate_positive_integer "delay_ms" "$delay_ms"

calibration_campaign_id="${campaign_id}-calibration"
campaign_note="db-thread-scarcity-v1 dbPool=$db_pool_size platformTomcatThreads=$tomcat_worker_threads delayMs=$delay_ms vus=$load_vus"

failures=()
build_pending="false"
if [[ "$registry_images" != "true" ]]; then
  build_pending="true"
fi

if [[ "$skip_calibration" != "true" ]]; then
  run_matrix "scenario-02-db-io:calibration" "$calibration_campaign_id" "1" "$build_pending" "$campaign_note calibration"
  build_pending="false"
fi

if [[ "$skip_calibration" == "true" && "$registry_images" != "true" ]]; then
  build_pending="true"
fi

run_matrix "scenario-02-db-io:measured" "$campaign_id" "$repeat_count" "$build_pending" "$campaign_note"

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "DB thread-scarcity campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "DB thread-scarcity campaign finished successfully: $campaign_id"
