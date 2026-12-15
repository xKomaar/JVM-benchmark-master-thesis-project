#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-benchmark-suite.sh \
    [--campaign-id 2026-04-25-benchmark-suite] \
    [--baseline-campaign-id 2026-04-25-benchmark-suite-baseline] \
    [--stress-campaign-id 2026-04-25-benchmark-suite-stress] \
    [--db-thread-scarcity-campaign-id 2026-04-25-benchmark-suite-db-thread-scarcity] \
    [--cpu-control-campaign-id 2026-04-25-benchmark-suite-cpu-control] \
    [--jmh-campaign-id 2026-04-25-benchmark-suite-jmh] \
    [--pinning-campaign-id 2026-04-25-benchmark-suite-pinning] \
    [--results-root results] \
    [--registry-images] \
    [--include-controls] \
    [--skip-controls] \
    [--skip-jmh] \
    [--skip-pinning] \
    [--pinning-non-fatal] \
    [--skip-calibration] \
    [--skip-baseline-calibration] \
    [--skip-stress-calibration] \
    [--skip-control-calibration] \
    [--cooldown-seconds 10] \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--capacity-timeout-seconds 900] \
    [--verbose] \
    [--continue-on-error]

The script runs the full benchmark suite in one go:
  1. raw-results baseline campaign
  2. stress campaign
  3. thesis control campaigns, unless --skip-controls is used
  4. JMH CPU reference campaign, unless --skip-jmh is used
  5. virtual-thread pinning/JFR campaign, unless --skip-pinning is used

It creates separate campaign directories by deriving:
  - <campaign-id>-baseline
  - <campaign-id>-stress
  - <campaign-id>-db-thread-scarcity unless --skip-controls is used
  - <campaign-id>-cpu-control unless --skip-controls is used
  - <campaign-id>-jmh unless --skip-jmh is used
  - <campaign-id>-pinning unless --skip-pinning is used

With --registry-images, images are pulled through compose.registry.yaml.
It requires IMAGE_TAG=vMAJOR.MINOR.PATCH and rejects IMAGE_TAG=latest.
With --pinning-non-fatal, pinning/JFR failures are reported as optional
failures and do not make the full suite exit non-zero.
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

run_step() {
  local step_name="$1"
  shift

  verbose_log "Running step $step_name"
  if ! (
    cd "$repo_root"
    "$@"
  ); then
    failures+=("$step_name")
    if [[ "$continue_on_error" != "true" ]]; then
      echo "Benchmark suite stopped after failure in step $step_name." >&2
      exit 1
    fi
  fi
}

run_non_fatal_step() {
  local step_name="$1"
  shift

  verbose_log "Running non-fatal step $step_name"
  if ! (
    cd "$repo_root"
    "$@"
  ); then
    optional_failures+=("$step_name")
    echo "Benchmark suite recorded non-fatal failure in step $step_name." >&2
  fi
}

campaign_id="$(date +%F)-benchmark-suite"
baseline_campaign_id=""
stress_campaign_id=""
db_thread_scarcity_campaign_id=""
cpu_control_campaign_id=""
jmh_campaign_id=""
pinning_campaign_id=""
results_root="results"
continue_on_error="false"
verbose="false"
registry_images="false"
include_controls="true"
include_jmh="true"
include_pinning="true"
pinning_non_fatal="false"
skip_baseline_calibration="false"
skip_stress_calibration="false"
skip_control_calibration="false"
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
    --baseline-campaign-id)
      baseline_campaign_id="$2"
      shift 2
      ;;
    --stress-campaign-id)
      stress_campaign_id="$2"
      shift 2
      ;;
    --db-thread-scarcity-campaign-id)
      db_thread_scarcity_campaign_id="$2"
      shift 2
      ;;
    --cpu-control-campaign-id)
      cpu_control_campaign_id="$2"
      shift 2
      ;;
    --jmh-campaign-id)
      jmh_campaign_id="$2"
      shift 2
      ;;
    --pinning-campaign-id)
      pinning_campaign_id="$2"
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
    --include-controls)
      include_controls="true"
      shift
      ;;
    --skip-controls)
      include_controls="false"
      shift
      ;;
    --skip-jmh)
      include_jmh="false"
      shift
      ;;
    --skip-pinning)
      include_pinning="false"
      shift
      ;;
    --pinning-non-fatal)
      pinning_non_fatal="true"
      shift
      ;;
    --skip-calibration)
      skip_baseline_calibration="true"
      skip_stress_calibration="true"
      skip_control_calibration="true"
      shift
      ;;
    --skip-baseline-calibration)
      skip_baseline_calibration="true"
      shift
      ;;
    --skip-stress-calibration)
      skip_stress_calibration="true"
      shift
      ;;
    --skip-control-calibration)
      skip_control_calibration="true"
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

if [[ -z "$baseline_campaign_id" ]]; then
  baseline_campaign_id="${campaign_id}-baseline"
fi

if [[ -z "$stress_campaign_id" ]]; then
  stress_campaign_id="${campaign_id}-stress"
fi

if [[ -z "$db_thread_scarcity_campaign_id" ]]; then
  db_thread_scarcity_campaign_id="${campaign_id}-db-thread-scarcity"
fi

if [[ -z "$cpu_control_campaign_id" ]]; then
  cpu_control_campaign_id="${campaign_id}-cpu-control"
fi

if [[ -z "$jmh_campaign_id" ]]; then
  jmh_campaign_id="${campaign_id}-jmh"
fi

if [[ -z "$pinning_campaign_id" ]]; then
  pinning_campaign_id="${campaign_id}-pinning"
fi

failures=()
optional_failures=()

baseline_args=(
  bash benchmark/results/run-baseline-campaign.sh
  --campaign-id "$baseline_campaign_id"
  --results-root "$results_root"
)
baseline_args+=("${capacity_args[@]}")

if [[ "$registry_images" == "true" ]]; then
  baseline_args+=(--registry-images)
fi
if [[ "$skip_baseline_calibration" == "true" ]]; then
  baseline_args+=(--skip-calibration)
fi
if [[ "$verbose" == "true" ]]; then
  baseline_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" ]]; then
  baseline_args+=(--continue-on-error)
fi

stress_args=(
  bash benchmark/results/run-stress-campaign.sh
  --campaign-id "$stress_campaign_id"
  --results-root "$results_root"
)
stress_args+=("${capacity_args[@]}")

if [[ "$registry_images" == "true" ]]; then
  stress_args+=(--registry-images)
fi
if [[ "$skip_stress_calibration" == "true" ]]; then
  stress_args+=(--skip-calibration)
fi
if [[ "$verbose" == "true" ]]; then
  stress_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" ]]; then
  stress_args+=(--continue-on-error)
fi

db_thread_scarcity_args=(
  bash benchmark/results/run-db-thread-scarcity-campaign.sh
  --campaign-id "$db_thread_scarcity_campaign_id"
  --results-root "$results_root"
)
db_thread_scarcity_args+=("${capacity_args[@]}")

if [[ "$registry_images" == "true" ]]; then
  db_thread_scarcity_args+=(--registry-images)
fi
if [[ "$skip_control_calibration" == "true" ]]; then
  db_thread_scarcity_args+=(--skip-calibration)
fi
if [[ "$verbose" == "true" ]]; then
  db_thread_scarcity_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" ]]; then
  db_thread_scarcity_args+=(--continue-on-error)
fi

cpu_control_args=(
  bash benchmark/results/run-cpu-control-campaign.sh
  --campaign-id "$cpu_control_campaign_id"
  --results-root "$results_root"
)
cpu_control_args+=("${capacity_args[@]}")

if [[ "$registry_images" == "true" ]]; then
  cpu_control_args+=(--registry-images)
fi
if [[ "$skip_control_calibration" == "true" ]]; then
  cpu_control_args+=(--skip-calibration)
fi
if [[ "$verbose" == "true" ]]; then
  cpu_control_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" ]]; then
  cpu_control_args+=(--continue-on-error)
fi

jmh_args=(
  bash benchmark/results/run-jmh-campaign.sh
  --campaign-id "$jmh_campaign_id"
  --results-root "$results_root"
)

if [[ "$verbose" == "true" ]]; then
  jmh_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" ]]; then
  jmh_args+=(--continue-on-error)
fi

pinning_args=(
  bash benchmark/results/run-pinning-campaign.sh
  --campaign-id "$pinning_campaign_id"
  --results-root "$results_root"
)

if [[ "$verbose" == "true" ]]; then
  pinning_args+=(--verbose)
fi
if [[ "$continue_on_error" == "true" || "$pinning_non_fatal" == "true" ]]; then
  pinning_args+=(--continue-on-error)
fi

echo "Benchmark suite:"
echo "  suite id:           $campaign_id"
echo "  baseline id:        $baseline_campaign_id"
echo "  stress id:          $stress_campaign_id"
if [[ "$include_controls" == "true" ]]; then
  echo "  db scarcity id:     $db_thread_scarcity_campaign_id"
  echo "  cpu control id:     $cpu_control_campaign_id"
fi
if [[ "$include_jmh" == "true" ]]; then
  echo "  jmh id:             $jmh_campaign_id"
fi
if [[ "$include_pinning" == "true" ]]; then
  echo "  pinning id:         $pinning_campaign_id"
fi
echo "  include controls:   $include_controls"
echo "  include jmh:        $include_jmh"
echo "  include pinning:    $include_pinning"
if [[ "$include_pinning" == "true" ]]; then
  echo "  pinning non-fatal:  $pinning_non_fatal"
fi
echo "  results root:       $results_root"
echo "  registry:           $registry_images"
if [[ "$min_available_memory_mb" != "0" || "$max_load_per_cpu" != "0" || "$min_free_disk_mb" != "0" ]]; then
  echo "  capacity guard:     memory=${min_available_memory_mb}MB load/cpu=$max_load_per_cpu disk=${min_free_disk_mb}MB cooldown=${cooldown_seconds}s"
fi

run_step "baseline" "${baseline_args[@]}"
run_step "stress" "${stress_args[@]}"
if [[ "$include_controls" == "true" ]]; then
  run_step "db-thread-scarcity" "${db_thread_scarcity_args[@]}"
  run_step "cpu-control" "${cpu_control_args[@]}"
fi
if [[ "$include_jmh" == "true" ]]; then
  run_step "jmh" "${jmh_args[@]}"
fi
if [[ "$include_pinning" == "true" ]]; then
  if [[ "$pinning_non_fatal" == "true" ]]; then
    run_non_fatal_step "pinning" "${pinning_args[@]}"
  else
    run_step "pinning" "${pinning_args[@]}"
  fi
fi

if ((${#failures[@]} > 0)); then
  echo "Benchmark suite completed with failures: ${failures[*]}" >&2
  exit 1
fi

if ((${#optional_failures[@]} > 0)); then
  echo "Benchmark suite completed with non-fatal optional failures: ${optional_failures[*]}" >&2
fi
