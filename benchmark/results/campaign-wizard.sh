#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/campaign-wizard.sh [options]

Options:
  --preset PRESET        Use preset: pilot, jvm-only, native-only, full-baseline,
                         full-suite, everything, io-stress, custom.
  --campaign-id ID       Override generated campaign id.
  --results-root PATH    Results root. Default: results.
  --registry-images      Use compose.registry.yaml and pull images from IMAGE_REGISTRY/IMAGE_TAG.
                         Requires IMAGE_TAG=vMAJOR.MINOR.PATCH and rejects IMAGE_TAG=latest.
  --local-build          Build images locally instead of using registry images.
  --include-controls     With full-suite, run db-thread-scarcity and cpu-control campaigns.
                          This is the default; kept for explicit CLI usage.
  --skip-controls        With full-suite, skip db-thread-scarcity and cpu-control.
  --print-only           Print the generated command and do not ask to run it.
  -h, --help             Show this help.

The wizard is a thin interactive wrapper over:
  - benchmark/results/run-campaign.sh
  - benchmark/results/run-baseline-campaign.sh
  - benchmark/results/run-benchmark-suite.sh
  - benchmark/results/run-stress-campaign.sh
  - benchmark/results/run-db-thread-scarcity-campaign.sh
  - benchmark/results/run-cpu-control-campaign.sh
  - benchmark/results/run-hypothesis-controls-campaign.sh
  - benchmark/results/run-jmh-campaign.sh
  - benchmark/results/run-pinning-campaign.sh
EOF
}

die() {
  echo "$*" >&2
  exit 1
}

validate_registry_image_tag() {
  if [[ "$registry_images" != "true" ]]; then
    return 0
  fi
  if [[ -z "${IMAGE_TAG:-}" ]]; then
    die "--registry-images requires IMAGE_TAG, e.g. IMAGE_TAG=v0.3.0."
  fi
  if [[ "$IMAGE_TAG" == "latest" ]]; then
    die "--registry-images does not allow IMAGE_TAG=latest; use a release tag, e.g. v0.3.0."
  fi
  if [[ ! "$IMAGE_TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    die "--registry-images requires IMAGE_TAG in vMAJOR.MINOR.PATCH format, got: $IMAGE_TAG"
  fi
}

ask_with_default() {
  local prompt="$1"
  local default="$2"
  local answer

  read -r -p "$prompt [$default]: " answer
  printf '%s' "${answer:-$default}"
}

ask_yes_no() {
  local prompt="$1"
  local default="$2"
  local suffix
  local answer

  case "$default" in
    y|Y)
      suffix="[Y/n]"
      ;;
    n|N)
      suffix="[y/N]"
      ;;
    *)
      die "Invalid yes/no default: $default"
      ;;
  esac

  while true; do
    read -r -p "$prompt $suffix: " answer
    answer="${answer:-$default}"
    case "$answer" in
      y|Y|yes|YES)
        return 0
        ;;
      n|N|no|NO)
        return 1
        ;;
      *)
        echo "Please answer y or n."
        ;;
    esac
  done
}

ask_positive_int() {
  local prompt="$1"
  local default="$2"
  local answer

  while true; do
    read -r -p "$prompt [$default]: " answer
    answer="${answer:-$default}"
    if [[ "$answer" =~ ^[0-9]+$ ]] && ((answer > 0)); then
      printf '%s' "$answer"
      return 0
    fi
    echo "Please enter a positive integer."
  done
}

normalize_preset() {
  case "$1" in
    1|pilot)
      printf 'pilot'
      ;;
    2|jvm-only|jvm)
      printf 'jvm-only'
      ;;
    3|native-only|native)
      printf 'native-only'
      ;;
    4|full-baseline|baseline)
      printf 'full-baseline'
      ;;
    5|full-suite|suite|baseline-and-stress|baseline+stress|full-suite-controls|suite-controls|baseline-stress-controls|baseline+stress+controls)
      printf 'full-suite'
      ;;
    6|everything|full-all|all|complete|complete-suite|full-suite-hypothesis|suite-hypothesis|full-suite+controls|full-suite-plus-hypothesis)
      printf 'everything'
      ;;
    7|io-stress|stress)
      printf 'io-stress'
      ;;
    8|custom)
      printf 'custom'
      ;;
    *)
      return 1
      ;;
  esac
}

scenario_from_token() {
  case "$1" in
    1|01|scenario-01-startup|startup)
      printf 'scenario-01-startup'
      ;;
    2|02|scenario-02-db-io|db|db-io)
      printf 'scenario-02-db-io'
      ;;
    3|03|scenario-03-http-fanout|http|http-fanout)
      printf 'scenario-03-http-fanout'
      ;;
    4|04|scenario-04-cpu-bound|cpu|cpu-bound)
      printf 'scenario-04-cpu-bound'
      ;;
    5|05|scenario-05-memory-bound|memory|memory-bound)
      printf 'scenario-05-memory-bound'
      ;;
    6|06|scenario-06-mixed-workload|mixed|checkout)
      printf 'scenario-06-mixed-workload'
      ;;
    *)
      return 1
      ;;
  esac
}

variant_from_token() {
  case "$1" in
    1|servlet-platform-jvm|platform-jvm)
      printf 'servlet-platform-jvm'
      ;;
    2|servlet-virtual-jvm|virtual-jvm)
      printf 'servlet-virtual-jvm'
      ;;
    3|reactive-jvm)
      printf 'reactive-jvm'
      ;;
    4|servlet-platform-native|platform-native)
      printf 'servlet-platform-native'
      ;;
    5|servlet-virtual-native|virtual-native)
      printf 'servlet-virtual-native'
      ;;
    6|reactive-native)
      printf 'reactive-native'
      ;;
    *)
      return 1
      ;;
  esac
}

add_unique() {
  local value="$1"
  local existing

  for existing in "${parsed_items[@]}"; do
    if [[ "$existing" == "$value" ]]; then
      return 0
    fi
  done

  parsed_items+=("$value")
}

parse_selection() {
  local kind="$1"
  local input="$2"
  local token
  local value

  parsed_items=()
  input="${input// /}"

  if [[ -z "$input" ]]; then
    return 1
  fi

  if [[ "$input" == "all" ]]; then
    if [[ "$kind" == "scenario" ]]; then
      parsed_items=("${SCENARIOS_ALL[@]}")
    else
      parsed_items=("${VARIANTS_ALL[@]}")
    fi
    return 0
  fi

  IFS=',' read -r -a tokens <<<"$input"
  for token in "${tokens[@]}"; do
    if [[ "$kind" == "scenario" ]]; then
      value="$(scenario_from_token "$token")" || return 1
    else
      value="$(variant_from_token "$token")" || return 1
    fi
    add_unique "$value"
  done

  [[ "${#parsed_items[@]}" -gt 0 ]]
}

choose_preset() {
  local input

  if [[ -n "$preset" ]]; then
    preset="$(normalize_preset "$preset")" || die "Unsupported preset: $preset"
    return 0
  fi

  cat <<'EOF'
Select campaign type:
  1. pilot         JVM smoke campaign for first VPS checks
  2. jvm-only      Scenarios 01-06, JVM variants only
  3. native-only   Scenarios 01-06, native variants only
  4. full-baseline Scenarios 01-06, all variants, 3 repeats
  5. full-suite    Baseline, stress, controls, JMH, pinning
  6. everything    Full-suite plus hypothesis-control campaigns
  7. io-stress     Scenarios 02/03/06 with higher latency and concurrency
  8. custom        Choose scenarios and variants manually
EOF

  while true; do
    read -r -p "Choice [1]: " input
    input="${input:-1}"
    if preset="$(normalize_preset "$input")"; then
      return 0
    fi
    echo "Invalid choice."
  done
}

choose_scenarios() {
  local input

  cat <<'EOF'
Select scenarios, comma-separated, or "all":
  1. scenario-01-startup
  2. scenario-02-db-io
  3. scenario-03-http-fanout
  4. scenario-04-cpu-bound
  5. scenario-05-memory-bound
  6. scenario-06-mixed-workload
EOF

  while true; do
    read -r -p "Scenarios [all]: " input
    input="${input:-all}"
    if parse_selection "scenario" "$input"; then
      selected_scenarios=("${parsed_items[@]}")
      return 0
    fi
    echo "Invalid scenario selection."
  done
}

choose_variants() {
  local input

  cat <<'EOF'
Select variants, comma-separated, or "all":
  1. servlet-platform-jvm
  2. servlet-virtual-jvm
  3. reactive-jvm
  4. servlet-platform-native
  5. servlet-virtual-native
  6. reactive-native
EOF

  while true; do
    read -r -p "Variants [1,2,3]: " input
    input="${input:-1,2,3}"
    if parse_selection "variant" "$input"; then
      selected_variants=("${parsed_items[@]}")
      return 0
    fi
    echo "Invalid variant selection."
  done
}

configure_preset() {
  selected_scenarios=()
  selected_variants=()
  baseline_script="false"
  suite_script="false"
  stress_script="false"
  hypothesis_controls_script="false"
  use_capacity_guard="false"
  include_controls="${include_controls:-false}"
  repeat_count="1"
  build_images="false"
  registry_images="true"
  verbose="true"
  skip_smoke="false"
  skip_memory="false"
  continue_on_error="false"
  pinning_non_fatal="false"
  notes="campaign-wizard-${preset}"

  case "$preset" in
    pilot)
      selected_scenarios=(
        "scenario-01-startup"
        "scenario-04-cpu-bound"
        "scenario-02-db-io"
      )
      selected_variants=("${VARIANTS_JVM[@]}")
      repeat_count="1"
      ;;
    jvm-only)
      selected_scenarios=("${SCENARIOS_ALL[@]}")
      selected_variants=("${VARIANTS_JVM[@]}")
      repeat_count="3"
      ;;
    native-only)
      selected_scenarios=("${SCENARIOS_ALL[@]}")
      selected_variants=("${VARIANTS_NATIVE[@]}")
      repeat_count="3"
      ;;
    full-baseline)
      baseline_script="true"
      notes=""
      ;;
    full-suite)
      suite_script="true"
      use_capacity_guard="true"
      pinning_non_fatal="true"
      if [[ "$skip_controls" == "true" ]]; then
        include_controls="false"
      else
        include_controls="true"
      fi
      notes=""
      ;;
    everything)
      suite_script="true"
      hypothesis_controls_script="true"
      use_capacity_guard="true"
      pinning_non_fatal="true"
      if [[ "$skip_controls" == "true" ]]; then
        include_controls="false"
      else
        include_controls="true"
      fi
      notes=""
      ;;
    io-stress)
      stress_script="true"
      notes=""
      ;;
    custom)
      choose_scenarios
      choose_variants
      repeat_count="$(ask_positive_int "Repeat count" "1")"
      if [[ "$image_source" == "registry" ]]; then
        registry_images="true"
        build_images="false"
      elif [[ "$image_source" == "local" ]]; then
        registry_images="false"
      elif ask_yes_no "Use registry images from GHCR" "y"; then
        registry_images="true"
        build_images="false"
      else
        registry_images="false"
      fi
      if [[ "$registry_images" == "false" ]]; then
        if ask_yes_no "Build images on first repeat" "y"; then
          build_images="true"
        else
          build_images="false"
        fi
      fi
      if ask_yes_no "Verbose logs" "y"; then
        verbose="true"
      else
        verbose="false"
      fi
      if ask_yes_no "Continue on error" "n"; then
        continue_on_error="true"
      fi
      if ask_yes_no "Skip smoke checks" "n"; then
        skip_smoke="true"
      fi
      if ask_yes_no "Skip memory harness" "n"; then
        skip_memory="true"
      fi
      ;;
    *)
      die "Unsupported preset: $preset"
      ;;
  esac
}

prompt_image_source_for_preset() {
  if [[ "$preset" == "custom" ]]; then
    return 0
  fi

  if [[ "$image_source" == "registry" ]]; then
    registry_images="true"
    build_images="false"
    return 0
  fi

  if [[ "$image_source" == "local" ]]; then
    registry_images="false"
    build_images="true"
    return 0
  fi

  if [[ "$print_only" == "true" ]]; then
    registry_images="true"
    build_images="false"
    return 0
  fi

  if ask_yes_no "Use registry images from GHCR" "y"; then
    registry_images="true"
    build_images="false"
  else
    registry_images="false"
    build_images="true"
  fi
}

prompt_common_options() {
  local suffix="$preset"
  local default_campaign_id

  if [[ "$preset" == "full-baseline" ]]; then
    suffix="baseline-raw-results"
  elif [[ "$preset" == "full-suite" ]]; then
    suffix="benchmark-suite"
  elif [[ "$preset" == "everything" ]]; then
    suffix="benchmark-suite-everything"
  elif [[ "$preset" == "io-stress" ]]; then
    suffix="stress-results"
  fi

  default_campaign_id="$(date +%F-%H%M)-${suffix}"

  if [[ -z "$campaign_id" ]]; then
    if [[ "$print_only" == "true" ]]; then
      campaign_id="$default_campaign_id"
    else
      campaign_id="$(ask_with_default "Campaign id" "$default_campaign_id")"
    fi
  fi

  if [[ -z "$results_root" ]]; then
    if [[ "$print_only" == "true" ]]; then
      results_root="results"
    else
      results_root="$(ask_with_default "Results root" "results")"
    fi
  fi
}

build_command() {
  cmd=()
  hypothesis_cmd=()

  capacity_args=()
  if [[ "$use_capacity_guard" == "true" ]]; then
    capacity_args=(
      --cooldown-seconds 10
      --min-available-memory-mb 2500
      --max-load-per-cpu 1.50
      --min-free-disk-mb 2048
      --capacity-timeout-seconds 900
    )
  fi

  if [[ "$baseline_script" == "true" ]]; then
    cmd=(
      bash benchmark/results/run-baseline-campaign.sh
      --campaign-id "$campaign_id"
      --results-root "$results_root"
    )
    if [[ "$registry_images" == "true" ]]; then
      cmd+=(--registry-images)
    fi
    cmd+=("${capacity_args[@]}")
    if [[ "$verbose" == "true" ]]; then
      cmd+=(--verbose)
    fi
    if [[ "$continue_on_error" == "true" ]]; then
      cmd+=(--continue-on-error)
    fi
    return 0
  fi

  if [[ "$suite_script" == "true" ]]; then
    cmd=(
      bash benchmark/results/run-benchmark-suite.sh
      --campaign-id "$campaign_id"
      --results-root "$results_root"
    )
    if [[ "$include_controls" == "true" ]]; then
      cmd+=(--include-controls)
    fi
    if [[ "$registry_images" == "true" ]]; then
      cmd+=(--registry-images)
    fi
    cmd+=("${capacity_args[@]}")
    if [[ "$verbose" == "true" ]]; then
      cmd+=(--verbose)
    fi
    if [[ "$continue_on_error" == "true" ]]; then
      cmd+=(--continue-on-error)
    fi
    if [[ "$pinning_non_fatal" == "true" ]]; then
      cmd+=(--pinning-non-fatal)
    fi
    if [[ "$hypothesis_controls_script" == "true" ]]; then
      hypothesis_cmd=(
        bash benchmark/results/run-hypothesis-controls-campaign.sh
        --campaign-id "${campaign_id}-hypothesis-controls"
        --results-root "$results_root"
      )
      if [[ "$registry_images" == "true" ]]; then
        hypothesis_cmd+=(--registry-images)
      elif [[ "$build_images" == "true" ]]; then
        hypothesis_cmd+=(--build)
      fi
      hypothesis_cmd+=("${capacity_args[@]}")
      if [[ "$verbose" == "true" ]]; then
        hypothesis_cmd+=(--verbose)
      fi
      if [[ "$continue_on_error" == "true" ]]; then
        hypothesis_cmd+=(--continue-on-error)
      fi
    fi
    return 0
  fi

  if [[ "$stress_script" == "true" ]]; then
    cmd=(
      bash benchmark/results/run-stress-campaign.sh
      --campaign-id "$campaign_id"
      --results-root "$results_root"
    )
    if [[ "$registry_images" == "true" ]]; then
      cmd+=(--registry-images)
    fi
    cmd+=("${capacity_args[@]}")
    if [[ "$verbose" == "true" ]]; then
      cmd+=(--verbose)
    fi
    if [[ "$continue_on_error" == "true" ]]; then
      cmd+=(--continue-on-error)
    fi
    return 0
  fi

  cmd=(
    bash benchmark/results/run-campaign.sh
    --campaign-id "$campaign_id"
    --results-root "$results_root"
    --repeat-count "$repeat_count"
  )

  local scenario
  for scenario in "${selected_scenarios[@]}"; do
    cmd+=(--scenario "$scenario")
  done

  local variant
  for variant in "${selected_variants[@]}"; do
    cmd+=(--variant "$variant")
  done

  if [[ "$build_images" == "true" ]]; then
    cmd+=(--build)
  fi
  if [[ "$registry_images" == "true" ]]; then
    cmd+=(--registry-images)
  fi
  cmd+=("${capacity_args[@]}")
  if [[ "$verbose" == "true" ]]; then
    cmd+=(--verbose)
  fi
  if [[ "$continue_on_error" == "true" ]]; then
    cmd+=(--continue-on-error)
  fi
  if [[ "$skip_smoke" == "true" ]]; then
    cmd+=(--skip-smoke)
  fi
  if [[ "$skip_memory" == "true" ]]; then
    cmd+=(--skip-memory)
  fi
  if [[ -n "$notes" ]]; then
    cmd+=(--notes "$notes")
  fi
}

print_summary() {
  echo
  echo "Campaign summary:"
  echo "  preset:       $preset"
  echo "  campaign id:  $campaign_id"
  echo "  results root: $results_root"

  if [[ "$baseline_script" == "true" ]]; then
    echo "  runner:       run-baseline-campaign.sh"
    echo "  registry:     $registry_images"
    if [[ "$registry_images" == "true" ]]; then
      echo "  image tag:    $IMAGE_TAG"
    fi
    echo "  build:        $build_images"
    return 0
  fi

  if [[ "$suite_script" == "true" ]]; then
    if [[ "$hypothesis_controls_script" == "true" ]]; then
      echo "  runner:       run-benchmark-suite.sh + run-hypothesis-controls-campaign.sh"
    else
      echo "  runner:       run-benchmark-suite.sh"
    fi
    echo "  baseline id:  ${campaign_id}-baseline"
    echo "  stress id:    ${campaign_id}-stress"
    echo "  baseline:     scenario-01..06, all variants, repeats 3"
    echo "  stress:       scenario-02/03/06, all variants, repeats 3"
    echo "  controls:     $include_controls"
    if [[ "$pinning_non_fatal" == "true" ]]; then
      echo "  pinning:      non-fatal optional step"
    else
      echo "  pinning:      fatal suite step"
    fi
    if [[ "$include_controls" == "true" ]]; then
      echo "  db control:   ${campaign_id}-db-thread-scarcity"
      echo "  cpu control:  ${campaign_id}-cpu-control (VUS=1)"
    fi
    if [[ "$hypothesis_controls_script" == "true" ]]; then
      echo "  hypothesis:   ${campaign_id}-hypothesis-controls"
    fi
    if [[ "$use_capacity_guard" == "true" ]]; then
      echo "  guard:        memory>=2500MB load/cpu<=1.50 disk>=2048MB cooldown=10s"
    fi
    echo "  registry:     $registry_images"
    if [[ "$registry_images" == "true" ]]; then
      echo "  image tag:    $IMAGE_TAG"
    fi
    echo "  build:        $build_images"
    return 0
  fi

  if [[ "$stress_script" == "true" ]]; then
    echo "  runner:       run-stress-campaign.sh"
    echo "  scenarios:    scenario-02-db-io scenario-03-http-fanout scenario-06-mixed-workload"
    echo "  variants:     ${VARIANTS_ALL[*]}"
    echo "  repeats:      3"
    echo "  registry:     $registry_images"
    if [[ "$registry_images" == "true" ]]; then
      echo "  image tag:    $IMAGE_TAG"
    fi
    echo "  build:        $build_images"
    return 0
  fi

  echo "  scenarios:    ${selected_scenarios[*]}"
  echo "  variants:     ${selected_variants[*]}"
  echo "  repeats:      $repeat_count"
  echo "  registry:     $registry_images"
  if [[ "$registry_images" == "true" ]]; then
    echo "  image tag:    $IMAGE_TAG"
  fi
  echo "  build:        $build_images"
  echo "  verbose:      $verbose"
  echo "  smoke:        $([[ "$skip_smoke" == "true" ]] && printf 'skipped' || printf 'enabled')"
  echo "  memory:       $([[ "$skip_memory" == "true" ]] && printf 'skipped' || printf 'enabled')"
}

print_one_command() {
  local i
  local command_name="$1"
  local command_length
  local command_value

  eval "command_length=\${#${command_name}[@]}"
  if ((command_length < 2)); then
    die "Internal error: command is empty"
  fi

  eval "command_value=\${${command_name}[0]}"
  printf '%q' "$command_value"
  eval "command_value=\${${command_name}[1]}"
  printf ' %q' "$command_value"
  for ((i = 2; i < command_length; i += 1)); do
    eval "command_value=\${${command_name}[$i]}"
    printf ' \\\n  %q' "$command_value"
  done
  printf '\n\n'
}

print_command() {
  echo
  echo "Command preview:"
  echo

  print_one_command cmd
  if ((${#hypothesis_cmd[@]} > 0)); then
    echo "# Then:"
    print_one_command hypothesis_cmd
  fi
}

ensure_repo_files() {
  [[ -f "$repo_root/benchmark/results/run-campaign.sh" ]] \
    || die "Missing benchmark/results/run-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-baseline-campaign.sh" ]] \
    || die "Missing benchmark/results/run-baseline-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-benchmark-suite.sh" ]] \
    || die "Missing benchmark/results/run-benchmark-suite.sh"
  [[ -f "$repo_root/benchmark/results/run-stress-campaign.sh" ]] \
    || die "Missing benchmark/results/run-stress-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-db-thread-scarcity-campaign.sh" ]] \
    || die "Missing benchmark/results/run-db-thread-scarcity-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-cpu-control-campaign.sh" ]] \
    || die "Missing benchmark/results/run-cpu-control-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-hypothesis-controls-campaign.sh" ]] \
    || die "Missing benchmark/results/run-hypothesis-controls-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-jmh-campaign.sh" ]] \
    || die "Missing benchmark/results/run-jmh-campaign.sh"
  [[ -f "$repo_root/benchmark/results/run-pinning-campaign.sh" ]] \
    || die "Missing benchmark/results/run-pinning-campaign.sh"
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

SCENARIOS_ALL=(
  "scenario-01-startup"
  "scenario-02-db-io"
  "scenario-03-http-fanout"
  "scenario-04-cpu-bound"
  "scenario-05-memory-bound"
  "scenario-06-mixed-workload"
)
VARIANTS_JVM=(
  "servlet-platform-jvm"
  "servlet-virtual-jvm"
  "reactive-jvm"
)
VARIANTS_NATIVE=(
  "servlet-platform-native"
  "servlet-virtual-native"
  "reactive-native"
)
VARIANTS_ALL=(
  "${VARIANTS_JVM[@]}"
  "${VARIANTS_NATIVE[@]}"
)

preset=""
campaign_id=""
results_root=""
print_only="false"
image_source=""
include_controls="false"
skip_controls="false"
parsed_items=()
selected_scenarios=()
selected_variants=()
cmd=()
hypothesis_cmd=()
capacity_args=()

while (($# > 0)); do
  case "$1" in
    --preset)
      preset="$2"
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
    --registry-images)
      if [[ "$image_source" == "local" ]]; then
        die "--registry-images cannot be combined with --local-build"
      fi
      image_source="registry"
      shift
      ;;
    --local-build)
      if [[ "$image_source" == "registry" ]]; then
        die "--local-build cannot be combined with --registry-images"
      fi
      image_source="local"
      shift
      ;;
    --include-controls)
      include_controls="true"
      skip_controls="false"
      shift
      ;;
    --skip-controls)
      include_controls="false"
      skip_controls="true"
      shift
      ;;
    --print-only)
      print_only="true"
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

ensure_repo_files
choose_preset
configure_preset
prompt_image_source_for_preset
validate_registry_image_tag
prompt_common_options
build_command
print_summary
print_command

if [[ "$print_only" == "true" ]]; then
  exit 0
fi

if ask_yes_no "Run now" "n"; then
  (
    cd "$repo_root"
    "${cmd[@]}"
    if ((${#hypothesis_cmd[@]} > 0)); then
      "${hypothesis_cmd[@]}"
    fi
  )
else
  echo "Nothing was run."
fi
