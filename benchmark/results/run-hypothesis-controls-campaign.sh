#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-hypothesis-controls-campaign.sh \
    [--campaign-id 2026-06-04-hypothesis-controls] \
    [--results-root results] \
    [--registry-images] \
    [--build] \
    [--repeat-count 3] \
    [--startup-repeat-count 5] \
    [--include-native-controls] \
    [--include-steady-state] \
    [--steady-state-repeat-count 1] \
    [--skip-startup] \
    [--skip-db-worker-scaling] \
    [--skip-db-pool-scaling] \
    [--skip-http-scaling] \
    [--skip-memory-control] \
    [--cooldown-seconds 10] \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--capacity-timeout-seconds 900] \
    [--verbose] \
    [--continue-on-error]

The script runs opt-in control campaigns intended to strengthen interpretation
of the benchmark hypotheses without changing application logic:
  - startup control: all six variants, 5 repeats by default
  - DB worker scaling: platform Tomcat workers 5, 10, 20, 40; DB pool 20
  - DB pool scaling: DB pool 5, 10, 20; platform Tomcat workers 40
  - HTTP fan-out scaling: VUS 10, 25, 50 with DELAY_MS=75
  - memory control: VUS 1, 2, 5, 10 with RECORDS=2000
  - optional long steady-state runs for HTTP, CPU, and memory scenarios

Concurrency controls use JVM variants by default. Use --include-native-controls
to add native variants. Long steady-state runs always use all six variants and
are disabled by default because they materially increase campaign duration.

The default capacity guard and cooldown are conservative for a 2 vCPU,
approximately 4 GiB VPS. Only one application variant is run at a time.
Use --registry-images on the VPS. --build is explicit because native image
builds can put substantial pressure on a small host.
EOF
}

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

validate_registry_image_tag() {
  if [[ "$registry_images" != "true" ]]; then
    return 0
  fi
  if [[ -z "${IMAGE_TAG:-}" ]]; then
    echo "--registry-images requires IMAGE_TAG, e.g. IMAGE_TAG=v0.3.0." >&2
    exit 1
  fi
  if [[ "$IMAGE_TAG" == "latest" ]]; then
    echo "--registry-images does not allow IMAGE_TAG=latest; use a release tag." >&2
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
  local scenario="$3"
  local repeats="$4"
  local note="$5"
  local build_for_step="$6"

  local args=(
    bash benchmark/results/run-campaign.sh
    --campaign-id "$campaign_id_for_step"
    --results-root "$results_root"
    --scenario "$scenario"
    --repeat-count "$repeats"
    --notes "$note"
    --cooldown-seconds "$cooldown_seconds"
    --min-available-memory-mb "$min_available_memory_mb"
    --max-load-per-cpu "$max_load_per_cpu"
    --min-free-disk-mb "$min_free_disk_mb"
    --capacity-timeout-seconds "$capacity_timeout_seconds"
  )

  local arg
  for arg in "${matrix_args[@]}"; do
    args+=("$arg")
  done
  for arg in "${selected_variants[@]}"; do
    args+=(--variant "$arg")
  done

  if [[ "$registry_images" == "true" ]]; then
    args+=(--registry-images)
  elif [[ "$build_images" == "true" && "$build_for_step" == "true" ]]; then
    args+=(--build)
  fi
  if [[ "$verbose" == "true" ]]; then
    args+=(--verbose)
  fi
  if [[ "$continue_on_error" == "true" ]]; then
    args+=(--continue-on-error)
  fi

  verbose_log "Running step $step_name"
  if ! (
    cd "$repo_root"
    local env_entry
    for env_entry in "${app_env_entries[@]}"; do
      export "$env_entry"
    done
    "${args[@]}"
  ); then
    failures+=("$step_name")
    if [[ "$continue_on_error" != "true" ]]; then
      echo "Hypothesis control campaign stopped after failure in step $step_name." >&2
      exit 1
    fi
  fi
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

campaign_id="$(date +%F)-hypothesis-controls"
results_root="results"
registry_images="false"
build_images="false"
repeat_count="3"
startup_repeat_count="5"
steady_state_repeat_count="1"
include_native_controls="false"
include_steady_state="false"
include_startup="true"
include_db_worker_scaling="true"
include_db_pool_scaling="true"
include_http_scaling="true"
include_memory_control="true"
cooldown_seconds="10"
min_available_memory_mb="2500"
max_load_per_cpu="1.50"
min_free_disk_mb="2048"
capacity_timeout_seconds="900"
verbose="false"
continue_on_error="false"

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
    --build)
      build_images="true"
      shift
      ;;
    --repeat-count)
      repeat_count="$2"
      shift 2
      ;;
    --startup-repeat-count)
      startup_repeat_count="$2"
      shift 2
      ;;
    --include-native-controls)
      include_native_controls="true"
      shift
      ;;
    --include-steady-state)
      include_steady_state="true"
      shift
      ;;
    --steady-state-repeat-count)
      steady_state_repeat_count="$2"
      shift 2
      ;;
    --skip-startup)
      include_startup="false"
      shift
      ;;
    --skip-db-worker-scaling)
      include_db_worker_scaling="false"
      shift
      ;;
    --skip-db-pool-scaling)
      include_db_pool_scaling="false"
      shift
      ;;
    --skip-http-scaling)
      include_http_scaling="false"
      shift
      ;;
    --skip-memory-control)
      include_memory_control="false"
      shift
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

if [[ "$registry_images" == "true" && "$build_images" == "true" ]]; then
  echo "--registry-images cannot be combined with --build." >&2
  exit 1
fi

validate_registry_image_tag
validate_positive_integer "--repeat-count" "$repeat_count"
validate_positive_integer "--startup-repeat-count" "$startup_repeat_count"
validate_positive_integer "--steady-state-repeat-count" "$steady_state_repeat_count"
validate_non_negative_integer "--cooldown-seconds" "$cooldown_seconds"
validate_non_negative_integer "--min-available-memory-mb" "$min_available_memory_mb"
validate_non_negative_number "--max-load-per-cpu" "$max_load_per_cpu"
validate_non_negative_integer "--min-free-disk-mb" "$min_free_disk_mb"
validate_non_negative_integer "--capacity-timeout-seconds" "$capacity_timeout_seconds"

jvm_variants=(
  servlet-platform-jvm
  servlet-virtual-jvm
  reactive-jvm
)
all_variants=(
  servlet-platform-jvm
  servlet-platform-native
  servlet-virtual-jvm
  servlet-virtual-native
  reactive-jvm
  reactive-native
)
control_variants=("${jvm_variants[@]}")
if [[ "$include_native_controls" == "true" ]]; then
  control_variants=("${all_variants[@]}")
fi

failures=()
all_variants_built="false"
control_variants_built="false"

verbose_log "Running reactive source-level safeguard"
(
  cd "$repo_root"
  bash benchmark/smoke/verify-reactive-nonblocking.sh
)

if [[ "$include_startup" == "true" ]]; then
  selected_variants=("${all_variants[@]}")
  matrix_args=()
  app_env_entries=()
  run_matrix \
    "startup-control" \
    "${campaign_id}-startup-control" \
    "scenario-01-startup" \
    "$startup_repeat_count" \
    "startup-control-v1 repeats=$startup_repeat_count" \
    "true"
  all_variants_built="true"
  control_variants_built="true"
fi

if [[ "$include_db_worker_scaling" == "true" ]]; then
  for workers in 5 10 20 40; do
    printf -v suffix '%02d' "$workers"
    selected_variants=("${control_variants[@]}")
    matrix_args=(
      --warmup-seconds 15
      --test-seconds 60
      --warmup-vus 5
      --vus 40
      --env DELAY_MS=50
    )
    app_env_entries=(
      "SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=20"
      "SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=20"
      "SPRING_R2DBC_POOL_MAX_SIZE=20"
      "SPRING_R2DBC_POOL_INITIAL_SIZE=20"
      "SERVER_TOMCAT_THREADS_MAX=$workers"
      "SERVER_TOMCAT_THREADS_MIN_SPARE=$workers"
    )
    build_for_step="false"
    if [[ "$control_variants_built" != "true" ]]; then
      build_for_step="true"
    fi
    run_matrix \
      "db-thread-scaling-workers-$suffix" \
      "${campaign_id}-db-thread-scaling-workers-$suffix" \
      "scenario-02-db-io" \
      "$repeat_count" \
      "db-thread-scaling-v1 dbPool=20 platformTomcatThreads=$workers delayMs=50 vus=40" \
      "$build_for_step"
    control_variants_built="true"
    if [[ "$include_native_controls" == "true" ]]; then
      all_variants_built="true"
    fi
  done
fi

if [[ "$include_db_pool_scaling" == "true" ]]; then
  for pool_size in 5 10 20; do
    printf -v suffix '%02d' "$pool_size"
    selected_variants=("${control_variants[@]}")
    matrix_args=(
      --warmup-seconds 15
      --test-seconds 60
      --warmup-vus 5
      --vus 40
      --env DELAY_MS=50
    )
    app_env_entries=(
      "SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=$pool_size"
      "SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=$pool_size"
      "SPRING_R2DBC_POOL_MAX_SIZE=$pool_size"
      "SPRING_R2DBC_POOL_INITIAL_SIZE=$pool_size"
      "SERVER_TOMCAT_THREADS_MAX=40"
      "SERVER_TOMCAT_THREADS_MIN_SPARE=40"
    )
    build_for_step="false"
    if [[ "$control_variants_built" != "true" ]]; then
      build_for_step="true"
    fi
    run_matrix \
      "db-pool-scaling-pool-$suffix" \
      "${campaign_id}-db-pool-scaling-pool-$suffix" \
      "scenario-02-db-io" \
      "$repeat_count" \
      "db-pool-scaling-v1 dbPool=$pool_size platformTomcatThreads=40 delayMs=50 vus=40" \
      "$build_for_step"
    control_variants_built="true"
    if [[ "$include_native_controls" == "true" ]]; then
      all_variants_built="true"
    fi
  done
fi

if [[ "$include_http_scaling" == "true" ]]; then
  for load_vus in 10 25 50; do
    printf -v suffix '%03d' "$load_vus"
    selected_variants=("${control_variants[@]}")
    matrix_args=(
      --warmup-seconds 15
      --test-seconds 60
      --warmup-vus 5
      --vus "$load_vus"
      --env DELAY_MS=75
      --env TIMEOUT_MS=5000
    )
    app_env_entries=(
      "SERVER_TOMCAT_THREADS_MAX=20"
      "SERVER_TOMCAT_THREADS_MIN_SPARE=20"
    )
    build_for_step="false"
    if [[ "$control_variants_built" != "true" ]]; then
      build_for_step="true"
    fi
    run_matrix \
      "http-scaling-vus-$suffix" \
      "${campaign_id}-http-scaling-vus-$suffix" \
      "scenario-03-http-fanout" \
      "$repeat_count" \
      "http-scaling-v1 platformTomcatThreads=20 delayMs=75 vus=$load_vus" \
      "$build_for_step"
    control_variants_built="true"
    if [[ "$include_native_controls" == "true" ]]; then
      all_variants_built="true"
    fi
  done
fi

if [[ "$include_memory_control" == "true" ]]; then
  for load_vus in 1 2 5 10; do
    printf -v suffix '%02d' "$load_vus"
    selected_variants=("${control_variants[@]}")
    matrix_args=(
      --warmup-seconds 15
      --test-seconds 60
      --warmup-vus 1
      --vus "$load_vus"
      --env RECORDS=2000
      --env TOP_N=10
    )
    app_env_entries=(
      "SERVER_TOMCAT_THREADS_MAX=20"
      "SERVER_TOMCAT_THREADS_MIN_SPARE=20"
    )
    build_for_step="false"
    if [[ "$control_variants_built" != "true" ]]; then
      build_for_step="true"
    fi
    run_matrix \
      "memory-control-vus-$suffix" \
      "${campaign_id}-memory-control-vus-$suffix" \
      "scenario-05-memory-bound" \
      "$repeat_count" \
      "memory-control-v1 records=2000 vus=$load_vus" \
      "$build_for_step"
    control_variants_built="true"
    if [[ "$include_native_controls" == "true" ]]; then
      all_variants_built="true"
    fi
  done
fi

if [[ "$include_steady_state" == "true" ]]; then
  selected_variants=("${all_variants[@]}")
  build_for_step="false"
  if [[ "$all_variants_built" != "true" ]]; then
    build_for_step="true"
  fi

  matrix_args=(
    --warmup-seconds 120
    --test-seconds 300
    --warmup-vus 5
    --vus 25
    --env DELAY_MS=75
    --env TIMEOUT_MS=5000
  )
  app_env_entries=(
    "SERVER_TOMCAT_THREADS_MAX=20"
    "SERVER_TOMCAT_THREADS_MIN_SPARE=20"
  )
  run_matrix \
    "steady-state-http" \
    "${campaign_id}-steady-state-http" \
    "scenario-03-http-fanout" \
    "$steady_state_repeat_count" \
    "steady-state-v1 scenario=http warmup=120s duration=300s vus=25 delayMs=75" \
    "$build_for_step"
  all_variants_built="true"

  matrix_args=(
    --warmup-seconds 120
    --test-seconds 300
    --warmup-vus 1
    --vus 1
  )
  app_env_entries=(
    "SERVER_TOMCAT_THREADS_MAX=20"
    "SERVER_TOMCAT_THREADS_MIN_SPARE=20"
  )
  run_matrix \
    "steady-state-cpu" \
    "${campaign_id}-steady-state-cpu" \
    "scenario-04-cpu-bound" \
    "$steady_state_repeat_count" \
    "steady-state-v1 scenario=cpu warmup=120s duration=300s vus=1" \
    "false"

  matrix_args=(
    --warmup-seconds 120
    --test-seconds 300
    --warmup-vus 2
    --vus 5
    --env RECORDS=2000
    --env TOP_N=10
  )
  app_env_entries=(
    "SERVER_TOMCAT_THREADS_MAX=20"
    "SERVER_TOMCAT_THREADS_MIN_SPARE=20"
  )
  run_matrix \
    "steady-state-memory" \
    "${campaign_id}-steady-state-memory" \
    "scenario-05-memory-bound" \
    "$steady_state_repeat_count" \
    "steady-state-v1 scenario=memory warmup=120s duration=300s records=2000 vus=5" \
    "false"
fi

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "Hypothesis control campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "Hypothesis control campaign finished successfully: $campaign_id"
