#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-baseline-campaign.sh \
    [--campaign-id 2026-03-28-baseline-raw-results] \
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

The script runs the frozen raw-results campaign "raw-results-baseline-v3":
  - scenarios 01-06
  - six canonical variants
  - calibration preflight for scenarios 02-06 before the measured campaign
  - 3 repeats per scenario/variant
  - smoke-check enabled
  - steady-state memory enabled for scenarios 02-06
  - image build enabled on repeat 1
  - with --registry-images, images are pulled through compose.registry.yaml
    instead of being built locally. It requires IMAGE_TAG=vMAJOR.MINOR.PATCH
    and rejects IMAGE_TAG=latest.
EOF
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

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

campaign_id="$(date +%F)-baseline-raw-results"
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

run_calibration_preflight() {
  local calibration_campaign_id="${campaign_id}-calibration"
  local calibration_args=(
    bash benchmark/results/run-campaign.sh
    --campaign-id "$calibration_campaign_id"
    --results-root "$results_root"
    --repeat-count 1
    --verbose
    --skip-memory
    --notes "raw-results-baseline-v3-calibration"
    --scenario scenario-02-db-io
    --scenario scenario-03-http-fanout
    --scenario scenario-04-cpu-bound
    --scenario scenario-05-memory-bound
    --scenario scenario-06-mixed-workload
    --variant servlet-platform-jvm
    --variant servlet-platform-native
    --variant servlet-virtual-jvm
    --variant servlet-virtual-native
    --variant reactive-jvm
    --variant reactive-native
  )

  calibration_args+=("${capacity_args[@]}")

  if [[ "$registry_images" == "true" ]]; then
    calibration_args+=(--registry-images)
  else
    calibration_args+=(--build)
  fi

  if [[ "$verbose" != "true" ]]; then
    local filtered_args=()
    local arg
    for arg in "${calibration_args[@]}"; do
      if [[ "$arg" != "--verbose" ]]; then
        filtered_args+=("$arg")
      fi
    done
    calibration_args=("${filtered_args[@]}")
  fi

  (
    cd "$repo_root"
    "${calibration_args[@]}"
  )
}

run_args=(
  bash benchmark/results/run-campaign.sh
  --campaign-id "$campaign_id"
  --results-root "$results_root"
  --repeat-count 3
  --verbose
  --notes "raw-results-baseline-v3"
  --scenario scenario-01-startup
  --scenario scenario-02-db-io
  --scenario scenario-03-http-fanout
  --scenario scenario-04-cpu-bound
  --scenario scenario-05-memory-bound
  --scenario scenario-06-mixed-workload
  --variant servlet-platform-jvm
  --variant servlet-platform-native
  --variant servlet-virtual-jvm
  --variant servlet-virtual-native
  --variant reactive-jvm
  --variant reactive-native
)

run_args+=("${capacity_args[@]}")

if [[ "$skip_calibration" != "true" ]]; then
  (
    cd "$repo_root"
    run_calibration_preflight
  )
fi

if [[ "$registry_images" == "true" ]]; then
  run_args+=(--registry-images)
else
  if [[ "$skip_calibration" == "true" ]]; then
    run_args+=(--build)
  fi
fi

if [[ "$continue_on_error" == "true" ]]; then
  run_args+=(--continue-on-error)
fi

if [[ "$verbose" != "true" ]]; then
  filtered_args=()
  for arg in "${run_args[@]}"; do
    if [[ "$arg" != "--verbose" ]]; then
      filtered_args+=("$arg")
    fi
  done
  run_args=("${filtered_args[@]}")
fi

(
  cd "$repo_root"
  "${run_args[@]}"
)
