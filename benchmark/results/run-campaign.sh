#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-campaign.sh \
    [--campaign-id 2026-03-28-campaign] \
    [--results-root results] \
    [--scenario scenario-02-db-io] \
    [--variant servlet-platform-jvm] \
    [--repeat-count 3] \
    [--verbose] \
    [--build] \
    [--registry-images] \
    [--skip-smoke] \
    [--skip-memory] \
    [--sample-interval-ms 1000] \
    [--warmup-seconds 15] \
    [--test-seconds 60] \
    [--warmup-vus 5] \
    [--vus 50] \
    [--mode throughput|conflict] \
    [--k6-iterations 500] \
    [--k6-max-duration-seconds 300] \
    [--k6-warmup-iterations 100] \
    [--k6-warmup-max-duration-seconds 30] \
    [--env KEY=VALUE] \
    [--notes "Optional note"] \
    [--cooldown-seconds 10] \
    [--min-available-memory-mb 2500] \
    [--max-load-per-cpu 1.50] \
    [--min-free-disk-mb 2048] \
    [--capacity-timeout-seconds 900] \
    [--continue-on-error]

Notes:
  - Repeat --scenario and --variant to narrow the matrix.
  - Without explicit --scenario / --variant, the script runs all scenarios 01-06
    for all six canonical variants.
  - --build triggers image build only for the first repeat of each
    scenario/variant pair.
  - --registry-images adds compose.registry.yaml in every run and cannot be
    combined with --build. It requires IMAGE_TAG=vMAJOR.MINOR.PATCH and rejects
    IMAGE_TAG=latest.
  - Host capacity checks are disabled unless at least one capacity threshold is
    greater than 0. They are intended for long campaigns on a small VPS.
EOF
}

canonicalize_scenario() {
  case "$1" in
    scenario-01-startup|01|startup)
      printf 'scenario-01-startup'
      ;;
    scenario-02-db-io|02|db|db-io)
      printf 'scenario-02-db-io'
      ;;
    scenario-03-http-fanout|03|http|http-fanout)
      printf 'scenario-03-http-fanout'
      ;;
    scenario-04-cpu-bound|04|cpu|cpu-bound)
      printf 'scenario-04-cpu-bound'
      ;;
    scenario-05-memory-bound|05|memory|memory-bound)
      printf 'scenario-05-memory-bound'
      ;;
    scenario-06-mixed-workload|06|mixed|checkout)
      printf 'scenario-06-mixed-workload'
      ;;
    *)
      echo "Unsupported scenario: $1" >&2
      exit 1
      ;;
  esac
}

canonicalize_variant() {
  case "$1" in
    servlet-platform-jvm|platform-jvm)
      printf 'servlet-platform-jvm'
      ;;
    servlet-platform-native|platform-native)
      printf 'servlet-platform-native'
      ;;
    servlet-virtual-jvm|virtual-jvm)
      printf 'servlet-virtual-jvm'
      ;;
    servlet-virtual-native|virtual-native)
      printf 'servlet-virtual-native'
      ;;
    reactive-jvm)
      printf 'reactive-jvm'
      ;;
    reactive-native)
      printf 'reactive-native'
      ;;
    *)
      echo "Unsupported variant: $1" >&2
      exit 1
      ;;
  esac
}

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

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

campaign_id=""
results_root="results"
repeat_count="1"
verbose="false"
build_images="false"
registry_images="false"
skip_smoke="false"
skip_memory="false"
sample_interval_ms=""
warmup_seconds=""
test_seconds=""
warmup_vus=""
vus=""
mode=""
k6_iterations=""
k6_max_duration_seconds=""
k6_warmup_iterations=""
k6_warmup_max_duration_seconds=""
notes=""
continue_on_error="false"
cooldown_seconds="0"
min_available_memory_mb="0"
max_load_per_cpu="0"
min_free_disk_mb="0"
capacity_timeout_seconds="900"
scenario_inputs=()
variant_inputs=()
extra_envs=()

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
    --scenario)
      scenario_inputs+=("$(canonicalize_scenario "$2")")
      shift 2
      ;;
    --variant)
      variant_inputs+=("$(canonicalize_variant "$2")")
      shift 2
      ;;
    --repeat-count)
      repeat_count="$2"
      shift 2
      ;;
    --verbose)
      verbose="true"
      shift
      ;;
    --build)
      build_images="true"
      shift
      ;;
    --registry-images)
      registry_images="true"
      shift
      ;;
    --skip-smoke)
      skip_smoke="true"
      shift
      ;;
    --skip-memory)
      skip_memory="true"
      shift
      ;;
    --sample-interval-ms)
      sample_interval_ms="$2"
      shift 2
      ;;
    --warmup-seconds)
      warmup_seconds="$2"
      shift 2
      ;;
    --test-seconds)
      test_seconds="$2"
      shift 2
      ;;
    --warmup-vus)
      warmup_vus="$2"
      shift 2
      ;;
    --vus)
      vus="$2"
      shift 2
      ;;
    --mode)
      mode="$2"
      shift 2
      ;;
    --k6-iterations)
      k6_iterations="$2"
      shift 2
      ;;
    --k6-max-duration-seconds)
      k6_max_duration_seconds="$2"
      shift 2
      ;;
    --k6-warmup-iterations)
      k6_warmup_iterations="$2"
      shift 2
      ;;
    --k6-warmup-max-duration-seconds)
      k6_warmup_max_duration_seconds="$2"
      shift 2
      ;;
    --env)
      if [[ "$2" != *=* ]]; then
        echo "Invalid --env value: $2. Expected KEY=VALUE." >&2
        exit 1
      fi
      extra_envs+=("$2")
      shift 2
      ;;
    --notes)
      notes="$2"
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

if ! [[ "$repeat_count" =~ ^[0-9]+$ ]] || ((repeat_count <= 0)); then
  echo "--repeat-count must be a positive integer." >&2
  exit 1
fi
validate_non_negative_integer "--cooldown-seconds" "$cooldown_seconds"
validate_non_negative_integer "--min-available-memory-mb" "$min_available_memory_mb"
validate_non_negative_number "--max-load-per-cpu" "$max_load_per_cpu"
validate_non_negative_integer "--min-free-disk-mb" "$min_free_disk_mb"
validate_non_negative_integer "--capacity-timeout-seconds" "$capacity_timeout_seconds"

if [[ "$registry_images" == "true" && "$build_images" == "true" ]]; then
  echo "--registry-images cannot be combined with --build." >&2
  exit 1
fi
validate_registry_image_tag

if [[ -z "$campaign_id" ]]; then
  campaign_id="$(date +%F)-campaign"
fi

if [[ "${#scenario_inputs[@]}" -eq 0 ]]; then
  scenario_inputs=(
    "scenario-01-startup"
    "scenario-02-db-io"
    "scenario-03-http-fanout"
    "scenario-04-cpu-bound"
    "scenario-05-memory-bound"
    "scenario-06-mixed-workload"
  )
fi

if [[ "${#variant_inputs[@]}" -eq 0 ]]; then
  variant_inputs=(
    "servlet-platform-jvm"
    "servlet-platform-native"
    "servlet-virtual-jvm"
    "servlet-virtual-native"
    "reactive-jvm"
    "reactive-native"
  )
fi

failures=()
total_runs=$(( ${#scenario_inputs[@]} * ${#variant_inputs[@]} * repeat_count ))
current_run=0

for scenario in "${scenario_inputs[@]}"; do
  for variant in "${variant_inputs[@]}"; do
    repeat=1
    while (( repeat <= repeat_count )); do
      current_run=$((current_run + 1))
      run_args=(
        bash benchmark/results/run-variant.sh
        --campaign-id "$campaign_id"
        --results-root "$results_root"
        --scenario "$scenario"
        --variant "$variant"
        --repeat "$repeat"
      )
      if [[ "$verbose" == "true" ]]; then
        run_args+=(--verbose)
      fi

      if [[ "$build_images" == "true" && "$repeat" == "1" ]]; then
        run_args+=(--build)
      fi
      if [[ "$registry_images" == "true" ]]; then
        run_args+=(--registry-images)
      fi
      if [[ "$skip_smoke" == "true" ]]; then
        run_args+=(--skip-smoke)
      fi
      if [[ "$skip_memory" == "true" ]]; then
        run_args+=(--skip-memory)
      fi
      if [[ -n "$sample_interval_ms" ]]; then
        run_args+=(--sample-interval-ms "$sample_interval_ms")
      fi
      if [[ -n "$warmup_seconds" ]]; then
        run_args+=(--warmup-seconds "$warmup_seconds")
      fi
      if [[ -n "$test_seconds" ]]; then
        run_args+=(--test-seconds "$test_seconds")
      fi
      if [[ -n "$warmup_vus" ]]; then
        run_args+=(--warmup-vus "$warmup_vus")
      fi
      if [[ -n "$vus" ]]; then
        run_args+=(--vus "$vus")
      fi
      if [[ -n "$mode" ]]; then
        run_args+=(--mode "$mode")
      fi
      if [[ -n "$k6_iterations" ]]; then
        run_args+=(--k6-iterations "$k6_iterations")
      fi
      if [[ -n "$k6_max_duration_seconds" ]]; then
        run_args+=(--k6-max-duration-seconds "$k6_max_duration_seconds")
      fi
      if [[ -n "$k6_warmup_iterations" ]]; then
        run_args+=(--k6-warmup-iterations "$k6_warmup_iterations")
      fi
      if [[ -n "$k6_warmup_max_duration_seconds" ]]; then
        run_args+=(--k6-warmup-max-duration-seconds "$k6_warmup_max_duration_seconds")
      fi
      if [[ -n "$notes" ]]; then
        run_args+=(--notes "$notes")
      fi

      for env_entry in "${extra_envs[@]}"; do
        run_args+=(--env "$env_entry")
      done

      if [[ "$min_available_memory_mb" != "0" || "$max_load_per_cpu" != "0" || "$min_free_disk_mb" != "0" ]]; then
        verbose_log "[$current_run/$total_runs] Waiting for host capacity before $scenario / $variant / repeat $repeat"
        (
          cd "$repo_root"
          bash benchmark/results/wait-for-host-capacity.sh \
            --min-available-memory-mb "$min_available_memory_mb" \
            --max-load-per-cpu "$max_load_per_cpu" \
            --min-free-disk-mb "$min_free_disk_mb" \
            --timeout-seconds "$capacity_timeout_seconds" \
            --disk-path "$repo_root" \
            --label "$scenario / $variant / repeat $repeat"
        )
      fi

      verbose_log "[$current_run/$total_runs] Running $scenario / $variant / repeat $repeat"
      if ! (
        cd "$repo_root"
        "${run_args[@]}"
      ); then
        failures+=("${scenario}:${variant}:repeat-${repeat}")
        verbose_log "Run failed: $scenario / $variant / repeat $repeat"
        if [[ "$continue_on_error" != "true" ]]; then
          echo "Campaign stopped after failure in ${scenario} / ${variant} / repeat ${repeat}." >&2
          exit 1
        fi
      else
        verbose_log "Run finished: $scenario / $variant / repeat $repeat"
      fi

      if (( current_run < total_runs )) && (( cooldown_seconds > 0 )); then
        verbose_log "Cooling down for ${cooldown_seconds}s before the next run"
        sleep "$cooldown_seconds"
      fi

      repeat=$((repeat + 1))
    done
  done
done

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "Campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "Campaign finished successfully: $campaign_id"
