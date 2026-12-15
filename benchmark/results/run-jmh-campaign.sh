#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-jmh-campaign.sh \
    [--campaign-id 2026-05-04-benchmark-suite-jmh] \
    [--results-root results] \
    [--repeat-count 3] \
    [--jmh-args "HashComputationBenchmark -wi 2 -i 3 -f 1 -r 1s -w 1s"] \
    [--verbose] \
    [--continue-on-error]

The script runs the JVM JMH reference benchmark for scenario-04 CPU-bound.
It writes one run directory per repeat:
  - jmh-result.json
  - jmh.log
  - run-metadata.json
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

write_metadata() {
  local run_dir="$1"
  local repeat_number="$2"
  local run_id="$3"
  local metadata_abs="$run_dir/run-metadata.json"

  (
    cd "$repo_root"
    bash benchmark/results/write-run-metadata.sh \
      --scenario scenario-04-cpu-jmh \
      --application jmh-bench \
      --runtime jvm \
      --concurrency-model none \
      --profiles "" \
      --compose-service none \
      --cpu-limit host \
      --memory-limit host \
      --campaign-id "$campaign_id" \
      --run-id "$run_id" \
      --repeat "$repeat_number" \
      --tomcat-worker-threads none \
      --jdbc-pool-max-size none \
      --r2dbc-pool-max-size none \
      --reactive-server-io-worker-count none \
      --reactive-workload-scheduler-parallelism none \
      --upstream-transport none \
      --upstream-connect-timeout-ms none \
      --jvm-gc G1 \
      --jvm-java-tool-options "-XX:+UseG1GC" \
      --jvm-xms not-set \
      --jvm-xmx not-set \
      --jvm-runtime-base-image host-jdk \
      --native-build-strategy none \
      --native-builder-image none \
      --native-runtime-base-image none \
      --image-source local-jvm \
      --image-registry none \
      --image-tag none \
      --generator-mode jmh \
      --generator-warmup none \
      --generator-duration none \
      --generator-vus none \
      --generator-iterations none \
      --generator-warmup-vus none \
      --generator-warmup-iterations none \
      --generator-max-duration none \
      --generator-warmup-max-duration none \
      --generator-env "JMH_ARGS=$jmh_args" \
      --startup-result none \
      --k6-summary none \
      --steady-state-memory-summary none \
      --steady-state-memory-samples none \
      --notes "jmh-cpu-reference-v1" \
      --out "$metadata_abs"
  )
}

run_repeat() {
  local repeat_number="$1"
  local repeat_padded
  local run_id
  local run_dir
  local result_abs
  local log_abs

  repeat_padded="$(printf '%02d' "$repeat_number")"
  run_id="scenario-04-cpu-jmh-jmh-jvm-repeat-$repeat_padded"
  run_dir="$results_root_abs/$campaign_id/scenario-04-cpu-jmh/jmh-jvm/repeat-$repeat_padded"
  result_abs="$run_dir/jmh-result.json"
  log_abs="$run_dir/jmh.log"

  if [[ -d "$run_dir" && -n "$(find "$run_dir" -mindepth 1 -maxdepth 1 -print -quit 2>/dev/null || true)" ]]; then
    echo "Run directory already exists and is not empty: $run_dir" >&2
    return 1
  fi
  mkdir -p "$run_dir"

  verbose_log "Running JMH repeat $repeat_number/$repeat_count (log: $log_abs)"
  if [[ "$verbose" == "true" ]]; then
    if ! (
      set -o pipefail
      cd "$repo_root"
      ./gradlew :jmh-bench:jmh --args "$jmh_args -rf json -rff $result_abs" 2>&1 | tee "$log_abs"
    ); then
      return 1
    fi
  else
    if ! (
      cd "$repo_root"
      ./gradlew :jmh-bench:jmh --args "$jmh_args -rf json -rff $result_abs" >"$log_abs" 2>&1
    ); then
      return 1
    fi
  fi

  if [[ ! -s "$result_abs" ]]; then
    echo "JMH did not produce result file: $result_abs" >&2
    return 1
  fi

  write_metadata "$run_dir" "$repeat_number" "$run_id"
  verbose_log "JMH result written to $result_abs"
}

campaign_id="$(date +%F)-jmh"
results_root="results"
repeat_count="3"
jmh_args="HashComputationBenchmark"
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
    --repeat-count)
      repeat_count="$2"
      shift 2
      ;;
    --jmh-args)
      jmh_args="$2"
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

validate_positive_integer "--repeat-count" "$repeat_count"

if [[ "$results_root" = /* ]]; then
  results_root_abs="$results_root"
else
  results_root_abs="$repo_root/$results_root"
fi

failures=()
for repeat_number in $(seq 1 "$repeat_count"); do
  if ! run_repeat "$repeat_number"; then
    failures+=("repeat-$repeat_number")
    if [[ "$continue_on_error" != "true" ]]; then
      echo "JMH campaign stopped after failure in repeat $repeat_number." >&2
      exit 1
    fi
  fi
done

if [[ "${#failures[@]}" -gt 0 ]]; then
  echo "JMH campaign finished with failures:" >&2
  printf ' - %s\n' "${failures[@]}" >&2
  exit 1
fi

verbose_log "JMH campaign finished successfully: $campaign_id"
