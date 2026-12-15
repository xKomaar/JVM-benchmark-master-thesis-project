#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-stress-campaign.sh \
    [--campaign-id 2026-04-25-stress-results] \
    [--results-root results] \
    [--registry-images] \
    [--skip-calibration] \
    [--cooldown-seconds 10] \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--capacity-timeout-seconds 900] \
    [--verbose] \
    [--continue-on-error]

The script runs the high-contention stress campaign "stress-results-v4":
  - scenarios 02, 03 and 06 only
  - six canonical variants
  - calibration preflight for the measured matrix
  - 3 repeats per scenario/variant
  - smoke-check enabled
  - steady-state memory enabled for the measured campaign
  - shared DB pool override to 20 connections for servlet/reactive variants
  - with --registry-images, images are pulled through compose.registry.yaml
    instead of being built locally. It requires IMAGE_TAG=vMAJOR.MINOR.PATCH
    and rejects IMAGE_TAG=latest.
EOF
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

verbose_log() {
  if [[ "${verbose:-false}" == "true" ]]; then
    printf '[%s] %s\n' "$(date '+%H:%M:%S')" "$*"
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
  local repeat_count="$3"
  local build_for_step="$4"
  local note="$5"
  shift 5

  local args=(
    bash benchmark/results/run-campaign.sh
    --campaign-id "$campaign_id_for_step"
    --results-root "$results_root"
    --repeat-count "$repeat_count"
    --verbose
    --notes "$note"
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

  while (($# > 0)); do
    args+=("$1")
    shift
  done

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
    export SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE="$jdbc_pool_max_size"
    export SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE="$jdbc_pool_min_idle"
    export SPRING_R2DBC_POOL_MAX_SIZE="$r2dbc_pool_max_size"
    export SPRING_R2DBC_POOL_INITIAL_SIZE="$r2dbc_pool_initial_size"
    "${args[@]}"
  ); then
    failures+=("$step_name")
    if [[ "$continue_on_error" != "true" ]]; then
      echo "Stress campaign stopped after failure in step $step_name." >&2
      exit 1
    fi
  fi
}

run_scenario_02() {
  local step_name="$1"
  local campaign_id_for_step="$2"
  local repeat_count="$3"
  local build_for_step="$4"
  local note="$5"

  run_matrix \
    "$step_name" \
    "$campaign_id_for_step" \
    "$repeat_count" \
    "$build_for_step" \
    "$note" \
    --scenario scenario-02-db-io \
    --warmup-seconds 20 \
    --test-seconds 90 \
    --warmup-vus 10 \
    --vus 80 \
    --env DELAY_MS=50
}

run_scenario_03() {
  local step_name="$1"
  local campaign_id_for_step="$2"
  local repeat_count="$3"
  local build_for_step="$4"
  local note="$5"

  run_matrix \
    "$step_name" \
    "$campaign_id_for_step" \
    "$repeat_count" \
    "$build_for_step" \
    "$note" \
    --scenario scenario-03-http-fanout \
    --warmup-seconds 20 \
    --test-seconds 90 \
    --warmup-vus 10 \
    --vus 100 \
    --env DELAY_MS=75 \
    --env TIMEOUT_MS=5000
}

run_scenario_06() {
  local step_name="$1"
  local campaign_id_for_step="$2"
  local repeat_count="$3"
  local build_for_step="$4"
  local note="$5"

  run_matrix \
    "$step_name" \
    "$campaign_id_for_step" \
    "$repeat_count" \
    "$build_for_step" \
    "$note" \
    --scenario scenario-06-mixed-workload \
    --mode throughput \
    --warmup-vus 15 \
    --vus 50 \
    --k6-warmup-iterations 200 \
    --k6-iterations 2000 \
    --k6-warmup-max-duration-seconds 45 \
    --k6-max-duration-seconds 600 \
    --env CART_ID_START=2001 \
    --env CART_ID_END=4000 \
    --env WARMUP_CART_ID_START=5001 \
    --env WARMUP_CART_ID_END=5200 \
    --env PRICING_DELAY_MS=50 \
    --env INVENTORY_DELAY_MS=50 \
    --env SHIPPING_DELAY_MS=50 \
    --env TIMEOUT_MS=5000
}

campaign_id="$(date +%F)-stress-results"
results_root="results"
continue_on_error="false"
verbose="false"
registry_images="false"
skip_calibration="false"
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

jdbc_pool_max_size="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-20}"
jdbc_pool_min_idle="${SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE:-$jdbc_pool_max_size}"
r2dbc_pool_max_size="${SPRING_R2DBC_POOL_MAX_SIZE:-20}"
r2dbc_pool_initial_size="${SPRING_R2DBC_POOL_INITIAL_SIZE:-$r2dbc_pool_max_size}"
calibration_campaign_id="${campaign_id}-calibration"

failures=()
build_pending="false"
if [[ "$registry_images" != "true" ]]; then
  build_pending="true"
fi

if [[ "$skip_calibration" != "true" ]]; then
  run_scenario_02 "scenario-02-db-io:calibration" "$calibration_campaign_id" "1" "$build_pending" "stress-results-v4-calibration"
  build_pending="false"
  run_scenario_03 "scenario-03-http-fanout:calibration" "$calibration_campaign_id" "1" "false" "stress-results-v4-calibration"
  run_scenario_06 "scenario-06-mixed-workload:calibration" "$calibration_campaign_id" "1" "false" "stress-results-v4-calibration"
fi

if [[ "$skip_calibration" == "true" && "$registry_images" != "true" ]]; then
  build_pending="true"
fi

run_scenario_02 "scenario-02-db-io:measured" "$campaign_id" "3" "$build_pending" "stress-results-v4"
build_pending="false"
run_scenario_03 "scenario-03-http-fanout:measured" "$campaign_id" "3" "false" "stress-results-v4"
run_scenario_06 "scenario-06-mixed-workload:measured" "$campaign_id" "3" "false" "stress-results-v4"

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "Stress campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "Stress campaign finished successfully: $campaign_id"
