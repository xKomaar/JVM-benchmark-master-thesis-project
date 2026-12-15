#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/run-variant.sh \
    --scenario scenario-03-http-fanout \
    --variant servlet-platform-jvm \
    [--campaign-id 2026-03-28-campaign] \
    [--repeat 1] \
    [--results-root results] \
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
    [--notes "Optional note"]

Canonical variants:
  - servlet-platform-jvm
  - servlet-platform-native
  - servlet-virtual-jvm
  - servlet-virtual-native
  - reactive-jvm
  - reactive-native

Notes:
  - Scenario 01 uses the startup harness and writes startup.json + run-metadata.json.
  - Scenarios 02-06 write k6-summary.json, run-metadata.json and, unless disabled,
    memory-samples.csv + memory-summary.json.
  - Runs also write container-state.json before cleanup when Docker inspect is available.
  - Scenarios 02/03/06 run db migrations before starting the benchmarked app.
  - Scenario 06 resets checkout state before smoke-check and again before the run.
  - --registry-images adds compose.registry.yaml, pulls images from IMAGE_REGISTRY/IMAGE_TAG,
    requires IMAGE_TAG=vMAJOR.MINOR.PATCH, rejects IMAGE_TAG=latest, and cannot be
    combined with --build.
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

verbose_log() {
  if [[ "${verbose:-false}" == "true" ]]; then
    printf '[%s] %s\n' "$(date '+%H:%M:%S')" "$*"
  fi
}

run_logged_step() {
  local log_file="$1"
  local description="$2"
  shift 2

  verbose_log "$description"
  if [[ "${verbose:-false}" == "true" ]]; then
    (
      set -o pipefail
      "$@" 2>&1 | tee "$log_file"
    )
  else
    "$@" >"$log_file" 2>&1
  fi
}

registry_retryable_log() {
  local log_file="$1"

  grep -Eiq \
    '(^|[^0-9])5[0-9][0-9]([^0-9]|$)|Bad Gateway|Service Unavailable|Gateway Timeout|Too Many Requests|timeout|connection reset|temporary failure' \
    "$log_file"
}

run_logged_step_with_registry_retry() {
  local log_file="$1"
  local description="$2"
  shift 2

  local max_attempts="${REGISTRY_PULL_ATTEMPTS:-3}"
  local retry_delay_seconds="${REGISTRY_PULL_RETRY_SECONDS:-20}"
  local attempt
  local exit_code

  if [[ "$registry_images" != "true" ]]; then
    run_logged_step "$log_file" "$description" "$@"
    return
  fi

  : >"$log_file"
  for attempt in $(seq 1 "$max_attempts"); do
    verbose_log "$description (attempt $attempt/$max_attempts)"
    {
      printf '[%s] Attempt %s/%s: %s\n' "$(date '+%H:%M:%S')" "$attempt" "$max_attempts" "$description"
    } >>"$log_file"

    if [[ "${verbose:-false}" == "true" ]]; then
      if (
        set -o pipefail
        "$@" 2>&1 | tee -a "$log_file"
      ); then
        return 0
      else
        exit_code="$?"
      fi
    else
      if "$@" >>"$log_file" 2>&1; then
        return 0
      else
        exit_code="$?"
      fi
    fi

    if (( attempt >= max_attempts )) || ! registry_retryable_log "$log_file"; then
      return "$exit_code"
    fi

    {
      printf '[%s] Transient registry/pull failure detected; retrying in %ss.\n' "$(date '+%H:%M:%S')" "$retry_delay_seconds"
    } >>"$log_file"
    sleep "$retry_delay_seconds"
  done
}

compose() {
  (
    cd "$repo_root"
    docker compose "${compose_files[@]}" "$@"
  )
}

compose_command_args() {
  printf '%s\n' "${compose_files[@]}"
}

run_in_repo() {
  (
    cd "$repo_root"
    "$@"
  )
}

wait_until() {
  local label="$1"
  local timeout_seconds="$2"
  shift 2

  local started_at
  local elapsed

  started_at="$(date +%s)"
  while true; do
    if "$@" >/dev/null 2>&1; then
      elapsed="$(($(date +%s) - started_at))"
      printf '%s ready after %ss\n' "$label" "$elapsed"
      return 0
    fi

    elapsed="$(($(date +%s) - started_at))"
    if (( elapsed >= timeout_seconds )); then
      echo "Timed out waiting for $label after ${timeout_seconds}s." >&2
      return 1
    fi

    sleep 1
  done
}

postgres_ready() {
  compose exec -T postgres pg_isready -U thesis -d thesisbench
}

upstream_mock_ready() {
  curl --silent --show-error --fail --output /dev/null \
    "http://localhost:8082/mock/pricing?productId=READY&delayMs=0&failRate=0"
}

app_ready() {
  local url="$1"
  curl --silent --show-error --fail --output /dev/null "${url}/actuator/health"
}

wait_for_dev_dependencies() {
  local dependency
  for dependency in "${deps_services[@]}"; do
    case "$dependency" in
      postgres)
        wait_until "postgres" 60 postgres_ready
        ;;
      upstream-mock)
        wait_until "upstream-mock" 60 upstream_mock_ready
        ;;
      *)
        echo "Unsupported dependency service: $dependency" >&2
        return 1
        ;;
    esac
  done
}

wait_for_app_readiness() {
  wait_until "$app_service" 120 app_ready "$base_url"
}

repo_relative_path() {
  python3 - "$repo_root" "$1" <<'PY'
import os
import sys

repo_root = os.path.abspath(sys.argv[1])
target = os.path.abspath(sys.argv[2])
print(os.path.relpath(target, repo_root))
PY
}

set_generator_env() {
  local key="$1"
  local value="$2"
  local entry="${key}=${value}"
  local index

  for index in "${!generator_env_entries[@]}"; do
    if [[ "${generator_env_entries[$index]}" == "${key}="* ]]; then
      generator_env_entries[$index]="$entry"
      return
    fi
  done

  generator_env_entries+=("$entry")
}

generator_env_value() {
  local key="$1"
  local default_value="$2"
  local env_entry

  for env_entry in "${generator_env_entries[@]}"; do
    if [[ "$env_entry" == "${key}="* ]]; then
      printf '%s' "${env_entry#*=}"
      return
    fi
  done

  printf '%s' "$default_value"
}

build_k6_command() {
  local summary_export="$1"
  shift

  built_k6_command=(k6 run)
  if [[ "$summary_export" != "none" ]]; then
    built_k6_command+=(--summary-export "$summary_export")
  fi

  local env_entry env_key override override_key replaced
  for env_entry in "${generator_env_entries[@]}"; do
    env_key="${env_entry%%=*}"
    replaced="false"
    for override in "$@"; do
      override_key="${override%%=*}"
      if [[ "$override_key" == "$env_key" ]]; then
        replaced="true"
        break
      fi
    done
    if [[ "$replaced" != "true" ]]; then
      built_k6_command+=(-e "$env_entry")
    fi
  done

  for override in "$@"; do
    built_k6_command+=(-e "$override")
  done

  built_k6_command+=("$k6_script")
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

resolve_scenario() {
  case "$scenario" in
    scenario-01-startup)
      scenario_group="startup"
      smoke_scenario="startup"
      k6_script=""
      ;;
    scenario-02-db-io)
      scenario_group="dev"
      smoke_scenario="db-io"
      k6_script="benchmark/k6/scenario-02-db-io.js"
      ;;
    scenario-03-http-fanout)
      scenario_group="dev"
      smoke_scenario="http-fanout"
      k6_script="benchmark/k6/scenario-03-http-fanout.js"
      ;;
    scenario-04-cpu-bound)
      scenario_group="clean"
      smoke_scenario="cpu-bound"
      k6_script="benchmark/k6/scenario-04-cpu-bound.js"
      ;;
    scenario-05-memory-bound)
      scenario_group="clean"
      smoke_scenario="memory-bound"
      k6_script="benchmark/k6/scenario-05-memory-bound.js"
      ;;
    scenario-06-mixed-workload)
      scenario_group="dev"
      smoke_scenario="mixed"
      k6_script="benchmark/k6/scenario-06-mixed-workload.js"
      ;;
  esac
}

resolve_variant() {
  cpu_limit="1.0"
  memory_limit="768m"
  deps_services=()
  tomcat_worker_threads="none"
  jdbc_pool_max_size="none"
  r2dbc_pool_max_size="none"
  reactive_server_io_worker_count="none"
  reactive_workload_scheduler_parallelism="none"
  upstream_transport="none"
  upstream_connect_timeout_ms="none"
  jvm_gc="none"
  jvm_java_tool_options="none"
  jvm_xms="none"
  jvm_xmx="none"
  jvm_runtime_base_image="none"
  native_build_strategy="none"
  native_builder_image="none"
  native_runtime_base_image="none"
  image_source="local-build"
  image_registry="none"
  image_tag="none"

  case "$variant" in
    servlet-platform-jvm)
      application="app-servlet"
      runtime="jvm"
      concurrency_model="platform"
      expected_mode="platform"
      base_url="http://localhost:8080"
      spring_profiles="platform"
      tomcat_worker_threads="${SERVER_TOMCAT_THREADS_MAX:-20}"
      ;;
    servlet-platform-native)
      application="app-servlet"
      runtime="native"
      concurrency_model="platform"
      expected_mode="platform"
      base_url="http://localhost:8080"
      spring_profiles="platform"
      tomcat_worker_threads="${SERVER_TOMCAT_THREADS_MAX:-20}"
      ;;
    servlet-virtual-jvm)
      application="app-servlet"
      runtime="jvm"
      concurrency_model="virtual"
      expected_mode="virtual"
      base_url="http://localhost:8083"
      spring_profiles="virtual"
      ;;
    servlet-virtual-native)
      application="app-servlet"
      runtime="native"
      concurrency_model="virtual"
      expected_mode="virtual"
      base_url="http://localhost:8083"
      spring_profiles="virtual"
      ;;
    reactive-jvm)
      application="app-reactive"
      runtime="jvm"
      concurrency_model="reactive"
      expected_mode="reactive"
      base_url="http://localhost:8081"
      spring_profiles=""
      reactive_server_io_worker_count="4"
      reactive_workload_scheduler_parallelism="4"
      ;;
    reactive-native)
      application="app-reactive"
      runtime="native"
      concurrency_model="reactive"
      expected_mode="reactive"
      base_url="http://localhost:8081"
      spring_profiles=""
      reactive_server_io_worker_count="4"
      reactive_workload_scheduler_parallelism="4"
      ;;
  esac

  case "${scenario_group}:${variant}" in
    startup:servlet-platform-jvm)
      app_service="app-servlet-platform-startup"
      compose_profile="bench-servlet-platform-startup"
      container_name="thesis-app-servlet-platform-startup"
      spring_profiles="startup,platform"
      ;;
    startup:servlet-platform-native)
      app_service="app-servlet-platform-startup-native"
      compose_profile="bench-servlet-platform-startup-native"
      container_name="thesis-app-servlet-platform-startup-native"
      spring_profiles="startup,platform"
      ;;
    startup:servlet-virtual-jvm)
      app_service="app-servlet-virtual-startup"
      compose_profile="bench-servlet-virtual-startup"
      container_name="thesis-app-servlet-virtual-startup"
      spring_profiles="startup,virtual"
      ;;
    startup:servlet-virtual-native)
      app_service="app-servlet-virtual-startup-native"
      compose_profile="bench-servlet-virtual-startup-native"
      container_name="thesis-app-servlet-virtual-startup-native"
      spring_profiles="startup,virtual"
      ;;
    startup:reactive-jvm)
      app_service="app-reactive-startup"
      compose_profile="bench-reactive-startup"
      container_name="thesis-app-reactive-startup"
      spring_profiles="startup"
      reactive_workload_scheduler_parallelism="none"
      reactive_server_io_worker_count="4"
      ;;
    startup:reactive-native)
      app_service="app-reactive-startup-native"
      compose_profile="bench-reactive-startup-native"
      container_name="thesis-app-reactive-startup-native"
      spring_profiles="startup"
      reactive_workload_scheduler_parallelism="none"
      reactive_server_io_worker_count="4"
      ;;
    clean:servlet-platform-jvm)
      app_service="app-servlet-platform-clean"
      compose_profile="bench-servlet-platform-clean"
      container_name="thesis-app-servlet-platform-clean"
      ;;
    clean:servlet-platform-native)
      app_service="app-servlet-platform-clean-native"
      compose_profile="bench-servlet-platform-clean-native"
      container_name="thesis-app-servlet-platform-clean-native"
      ;;
    clean:servlet-virtual-jvm)
      app_service="app-servlet-virtual-clean"
      compose_profile="bench-servlet-virtual-clean"
      container_name="thesis-app-servlet-virtual-clean"
      ;;
    clean:servlet-virtual-native)
      app_service="app-servlet-virtual-clean-native"
      compose_profile="bench-servlet-virtual-clean-native"
      container_name="thesis-app-servlet-virtual-clean-native"
      ;;
    clean:reactive-jvm)
      app_service="app-reactive-clean"
      compose_profile="bench-reactive-clean"
      container_name="thesis-app-reactive-clean"
      spring_profiles=""
      ;;
    clean:reactive-native)
      app_service="app-reactive-clean-native"
      compose_profile="bench-reactive-clean-native"
      container_name="thesis-app-reactive-clean-native"
      spring_profiles=""
      ;;
    dev:servlet-platform-jvm)
      app_service="app-servlet-platform"
      compose_profile="bench-servlet-platform"
      container_name="thesis-app-servlet-platform"
      spring_profiles="dev,platform"
      jdbc_pool_max_size="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
    dev:servlet-platform-native)
      app_service="app-servlet-platform-native"
      compose_profile="bench-servlet-platform-native"
      container_name="thesis-app-servlet-platform-native"
      spring_profiles="dev,platform"
      jdbc_pool_max_size="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
    dev:servlet-virtual-jvm)
      app_service="app-servlet-virtual"
      compose_profile="bench-servlet-virtual"
      container_name="thesis-app-servlet-virtual"
      spring_profiles="dev,virtual"
      jdbc_pool_max_size="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
    dev:servlet-virtual-native)
      app_service="app-servlet-virtual-native"
      compose_profile="bench-servlet-virtual-native"
      container_name="thesis-app-servlet-virtual-native"
      spring_profiles="dev,virtual"
      jdbc_pool_max_size="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
    dev:reactive-jvm)
      app_service="app-reactive-benchmark"
      compose_profile="bench-reactive"
      container_name="thesis-app-reactive-benchmark"
      spring_profiles="dev"
      r2dbc_pool_max_size="${SPRING_R2DBC_POOL_MAX_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
    dev:reactive-native)
      app_service="app-reactive-native"
      compose_profile="bench-reactive-native"
      container_name="thesis-app-reactive-native"
      spring_profiles="dev"
      r2dbc_pool_max_size="${SPRING_R2DBC_POOL_MAX_SIZE:-10}"
      deps_services=("postgres" "upstream-mock")
      ;;
  esac

  if [[ "$scenario" == "scenario-03-http-fanout" || "$scenario" == "scenario-06-mixed-workload" ]]; then
    upstream_transport="jdk-http-client-http1.1"
    upstream_connect_timeout_ms="3000"
  fi

  if [[ "$runtime" == "jvm" ]]; then
    jvm_gc="G1"
    jvm_java_tool_options="-XX:+UseG1GC"
    jvm_xms="not-set"
    jvm_xmx="not-set"
    jvm_runtime_base_image="eclipse-temurin:25-jre"
  else
    native_build_strategy="gradle-nativeCompile-default-config"
    native_builder_image="ghcr.io/graalvm/native-image-community:25"
    native_runtime_base_image="ubuntu:24.04"
  fi

  if [[ "$registry_images" == "true" ]]; then
    image_source="registry"
    image_registry="${IMAGE_REGISTRY:-ghcr.io/michalniebrzydowski/thesis-bench}"
    image_tag="$IMAGE_TAG"
  fi
}

resolve_dependency_services() {
  if [[ "$scenario_group" != "dev" ]]; then
    return
  fi

  case "$scenario" in
    scenario-02-db-io)
      deps_services=("postgres")
      ;;
    scenario-03-http-fanout|scenario-06-mixed-workload)
      deps_services=("postgres" "upstream-mock")
      ;;
  esac
}

resolve_reactive_runtime_tuning() {
  unset APP_REACTIVE_SERVER_IO_WORKER_COUNT || true
  unset APP_WORKLOAD_SCHEDULER_PARALLELISM || true

  if [[ "$concurrency_model" != "reactive" ]]; then
    return
  fi

  reactive_server_io_worker_count="${APP_REACTIVE_SERVER_IO_WORKER_COUNT:-4}"

  if [[ "$scenario" == "scenario-01-startup" ]]; then
    reactive_workload_scheduler_parallelism="none"
    export APP_REACTIVE_SERVER_IO_WORKER_COUNT="$reactive_server_io_worker_count"
    return
  fi

  local default_scheduler_parallelism="4"
  if [[ "$scenario" == "scenario-04-cpu-bound" || "$scenario" == "scenario-05-memory-bound" ]]; then
    default_scheduler_parallelism="$vus"
  fi

  reactive_workload_scheduler_parallelism="${APP_WORKLOAD_SCHEDULER_PARALLELISM:-$default_scheduler_parallelism}"
  export APP_REACTIVE_SERVER_IO_WORKER_COUNT="$reactive_server_io_worker_count"
  export APP_WORKLOAD_SCHEDULER_PARALLELISM="$reactive_workload_scheduler_parallelism"
}

resolve_generator_defaults() {
  generator_env_entries=()
  generator_mode="none"
  generator_warmup="none"
  generator_duration="none"
  generator_vus="none"
  generator_iterations="none"
  generator_warmup_vus="none"
  generator_warmup_iterations="none"
  generator_max_duration="none"
  generator_warmup_max_duration="none"
  memory_warmup_seconds="0"

  case "$scenario" in
    scenario-02-db-io)
      warmup_seconds="${warmup_seconds:-15}"
      test_seconds="${test_seconds:-60}"
      warmup_vus="${warmup_vus:-5}"
      vus="${vus:-30}"
      set_generator_env TARGET_BASE_URL "$base_url"
      set_generator_env ACCOUNT_ID "1"
      set_generator_env DELAY_MS "0"
      set_generator_env WARMUP_SECONDS "$warmup_seconds"
      set_generator_env TEST_SECONDS "$test_seconds"
      set_generator_env WARMUP_VUS "$warmup_vus"
      set_generator_env VUS "$vus"
      generator_warmup="${warmup_seconds}s"
      generator_duration="${test_seconds}s"
      generator_vus="$vus"
      generator_warmup_vus="$warmup_vus"
      memory_warmup_seconds="0"
      ;;
    scenario-03-http-fanout)
      warmup_seconds="${warmup_seconds:-15}"
      test_seconds="${test_seconds:-60}"
      warmup_vus="${warmup_vus:-5}"
      vus="${vus:-50}"
      set_generator_env TARGET_BASE_URL "$base_url"
      set_generator_env PRODUCT_ID "P123"
      set_generator_env DELAY_MS "0"
      set_generator_env FAIL_RATE "0"
      set_generator_env TIMEOUT_MS "3000"
      set_generator_env WARMUP_SECONDS "$warmup_seconds"
      set_generator_env TEST_SECONDS "$test_seconds"
      set_generator_env WARMUP_VUS "$warmup_vus"
      set_generator_env VUS "$vus"
      generator_warmup="${warmup_seconds}s"
      generator_duration="${test_seconds}s"
      generator_vus="$vus"
      generator_warmup_vus="$warmup_vus"
      memory_warmup_seconds="0"
      ;;
    scenario-04-cpu-bound)
      warmup_seconds="${warmup_seconds:-15}"
      test_seconds="${test_seconds:-60}"
      warmup_vus="${warmup_vus:-1}"
      vus="${vus:-1}"
      set_generator_env TARGET_BASE_URL "$base_url"
      set_generator_env PAYLOAD_SIZE_KB "64"
      set_generator_env ITERATIONS "5000"
      set_generator_env TIMEOUT_MS "30000"
      set_generator_env WARMUP_SECONDS "$warmup_seconds"
      set_generator_env TEST_SECONDS "$test_seconds"
      set_generator_env WARMUP_VUS "$warmup_vus"
      set_generator_env VUS "$vus"
      generator_warmup="${warmup_seconds}s"
      generator_duration="${test_seconds}s"
      generator_vus="$vus"
      generator_warmup_vus="$warmup_vus"
      memory_warmup_seconds="0"
      ;;
    scenario-05-memory-bound)
      warmup_seconds="${warmup_seconds:-15}"
      test_seconds="${test_seconds:-60}"
      warmup_vus="${warmup_vus:-2}"
      vus="${vus:-10}"
      set_generator_env TARGET_BASE_URL "$base_url"
      set_generator_env TOP_N "10"
      set_generator_env RECORDS "2000"
      set_generator_env WARMUP_SECONDS "$warmup_seconds"
      set_generator_env TEST_SECONDS "$test_seconds"
      set_generator_env WARMUP_VUS "$warmup_vus"
      set_generator_env VUS "$vus"
      generator_warmup="${warmup_seconds}s"
      generator_duration="${test_seconds}s"
      generator_vus="$vus"
      generator_warmup_vus="$warmup_vus"
      memory_warmup_seconds="0"
      ;;
    scenario-06-mixed-workload)
      mode="${mode:-throughput}"
      if [[ "$mode" == "throughput" ]]; then
        warmup_vus="${warmup_vus:-10}"
        vus="${vus:-25}"
        k6_warmup_iterations="${k6_warmup_iterations:-100}"
        k6_iterations="${k6_iterations:-500}"
        k6_warmup_max_duration_seconds="${k6_warmup_max_duration_seconds:-30}"
        k6_max_duration_seconds="${k6_max_duration_seconds:-300}"
        set_generator_env TARGET_BASE_URL "$base_url"
        set_generator_env MODE "throughput"
        set_generator_env VUS "$vus"
        set_generator_env ITERATIONS "$k6_iterations"
        set_generator_env WARMUP_VUS "$warmup_vus"
        set_generator_env WARMUP_ITERATIONS "$k6_warmup_iterations"
        set_generator_env WARMUP_MAX_DURATION_SECONDS "$k6_warmup_max_duration_seconds"
        set_generator_env MAX_DURATION_SECONDS "$k6_max_duration_seconds"
        set_generator_env CART_ID_START "1001"
        set_generator_env CART_ID_END "1500"
        set_generator_env WARMUP_CART_ID_START "1501"
        set_generator_env WARMUP_CART_ID_END "1600"
        set_generator_env CURRENCY "PLN"
        set_generator_env PRICING_DELAY_MS "0"
        set_generator_env INVENTORY_DELAY_MS "0"
        set_generator_env SHIPPING_DELAY_MS "0"
        set_generator_env PRICING_FAIL_RATE "0"
        set_generator_env INVENTORY_FAIL_RATE "0"
        set_generator_env SHIPPING_FAIL_RATE "0"
        set_generator_env TIMEOUT_MS "3000"
        set_generator_env AUTO_CUSTOMER_FOR_CART "true"
        generator_mode="throughput"
        generator_vus="$vus"
        generator_iterations="$k6_iterations"
        generator_warmup_vus="$warmup_vus"
        generator_warmup_iterations="$k6_warmup_iterations"
        generator_max_duration="${k6_max_duration_seconds}s"
        generator_warmup_max_duration="${k6_warmup_max_duration_seconds}s"
        memory_warmup_seconds="0"
      elif [[ "$mode" == "conflict" ]]; then
        warmup_seconds="${warmup_seconds:-15}"
        test_seconds="${test_seconds:-60}"
        warmup_vus="${warmup_vus:-2}"
        vus="${vus:-15}"
        set_generator_env TARGET_BASE_URL "$base_url"
        set_generator_env MODE "conflict"
        set_generator_env WARMUP_SECONDS "$warmup_seconds"
        set_generator_env TEST_SECONDS "$test_seconds"
        set_generator_env WARMUP_VUS "$warmup_vus"
        set_generator_env VUS "$vus"
        set_generator_env CART_ID "1001"
        set_generator_env CUSTOMER_ID "1"
        set_generator_env CURRENCY "PLN"
        set_generator_env PRICING_DELAY_MS "0"
        set_generator_env INVENTORY_DELAY_MS "0"
        set_generator_env SHIPPING_DELAY_MS "0"
        set_generator_env PRICING_FAIL_RATE "0"
        set_generator_env INVENTORY_FAIL_RATE "0"
        set_generator_env SHIPPING_FAIL_RATE "0"
        set_generator_env TIMEOUT_MS "3000"
        set_generator_env AUTO_CUSTOMER_FOR_CART "false"
        generator_mode="conflict"
        generator_warmup="${warmup_seconds}s"
        generator_duration="${test_seconds}s"
        generator_vus="$vus"
        generator_warmup_vus="$warmup_vus"
        memory_warmup_seconds="0"
      else
        echo "Unsupported --mode for scenario-06-mixed-workload: $mode" >&2
        exit 1
      fi
      ;;
  esac

  local env_entry env_key env_value
  for env_entry in "${extra_envs[@]}"; do
    env_key="${env_entry%%=*}"
    env_value="${env_entry#*=}"
    set_generator_env "$env_key" "$env_value"
  done
}

write_metadata() {
  local metadata_args=(
    bash benchmark/results/write-run-metadata.sh
    --scenario "$scenario"
    --application "$application"
    --runtime "$runtime"
    --concurrency-model "$concurrency_model"
    --profiles "$spring_profiles"
    --compose-service "$app_service"
    --cpu-limit "$cpu_limit"
    --memory-limit "$memory_limit"
    --campaign-id "$campaign_id"
    --run-id "$run_id"
    --repeat "$repeat_number"
    --tomcat-worker-threads "$tomcat_worker_threads"
    --jdbc-pool-max-size "$jdbc_pool_max_size"
    --r2dbc-pool-max-size "$r2dbc_pool_max_size"
    --reactive-server-io-worker-count "$reactive_server_io_worker_count"
    --reactive-workload-scheduler-parallelism "$reactive_workload_scheduler_parallelism"
    --upstream-transport "$upstream_transport"
    --upstream-connect-timeout-ms "$upstream_connect_timeout_ms"
    --jvm-gc "$jvm_gc"
    --jvm-java-tool-options "$jvm_java_tool_options"
    --jvm-xms "$jvm_xms"
    --jvm-xmx "$jvm_xmx"
    --jvm-runtime-base-image "$jvm_runtime_base_image"
    --native-build-strategy "$native_build_strategy"
    --native-builder-image "$native_builder_image"
    --native-runtime-base-image "$native_runtime_base_image"
    --image-source "$image_source"
    --image-registry "$image_registry"
    --image-tag "$image_tag"
    --generator-mode "$generator_mode"
    --generator-warmup "$generator_warmup"
    --generator-duration "$generator_duration"
    --generator-vus "$generator_vus"
    --generator-iterations "$generator_iterations"
    --generator-warmup-vus "$generator_warmup_vus"
    --generator-warmup-iterations "$generator_warmup_iterations"
    --generator-max-duration "$generator_max_duration"
    --generator-warmup-max-duration "$generator_warmup_max_duration"
    --startup-result "$startup_result_rel"
    --k6-summary "$k6_summary_rel"
    --steady-state-memory-summary "$memory_summary_rel"
    --steady-state-memory-samples "$memory_samples_rel"
    --notes "$notes"
    --out "$metadata_abs"
  )
  local env_entry
  for env_entry in "${generator_env_entries[@]}"; do
    metadata_args+=(--generator-env "$env_entry")
  done

  run_in_repo "${metadata_args[@]}"
  metadata_written="true"
}

reset_checkout() {
  run_in_repo ./gradlew :db-migrations:run --args=reset-checkout
}

cleanup() {
  capture_container_state
  if [[ -n "${metadata_abs:-}" && "${metadata_written:-false}" != "true" ]]; then
    write_metadata >/dev/null 2>&1 || true
  fi

  if [[ -n "${app_service:-}" && "${startup_managed_cleanup:-false}" != "true" ]]; then
    compose stop "$app_service" >/dev/null 2>&1 || true
  fi

  if [[ "${scenario_group:-}" == "dev" ]]; then
    compose stop postgres upstream-mock >/dev/null 2>&1 || true
  fi
}

capture_container_state() {
  if [[ -z "${run_dir:-}" || -z "${container_name:-}" || "${container_state_captured:-false}" == "true" ]]; then
    return
  fi

  local state_tmp="$run_dir/container-state.json.tmp"
  local state_out="$run_dir/container-state.json"
  if docker inspect --format '{{json .State}}' "$container_name" >"$state_tmp" 2>/dev/null; then
    mv "$state_tmp" "$state_out"
    container_state_captured="true"
  else
    rm -f "$state_tmp"
  fi
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"

scenario=""
variant=""
campaign_id=""
repeat_number="1"
results_root="results"
build_image="false"
registry_images="false"
skip_smoke="false"
skip_memory="false"
sample_interval_ms="1000"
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
verbose="false"
extra_envs=()

while (($# > 0)); do
  case "$1" in
    --scenario)
      scenario="$(canonicalize_scenario "$2")"
      shift 2
      ;;
    --variant)
      variant="$(canonicalize_variant "$2")"
      shift 2
      ;;
    --campaign-id)
      campaign_id="$2"
      shift 2
      ;;
    --repeat)
      repeat_number="$2"
      shift 2
      ;;
    --results-root)
      results_root="$2"
      shift 2
      ;;
    --verbose)
      verbose="true"
      shift
      ;;
    --build)
      build_image="true"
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

if [[ -z "$scenario" || -z "$variant" ]]; then
  usage
  exit 1
fi

if ! [[ "$repeat_number" =~ ^[0-9]+$ ]] || ((repeat_number <= 0)); then
  echo "--repeat must be a positive integer." >&2
  exit 1
fi

if ! [[ "$sample_interval_ms" =~ ^[0-9]+$ ]] || ((sample_interval_ms <= 0)); then
  echo "--sample-interval-ms must be a positive integer." >&2
  exit 1
fi

if [[ "$registry_images" == "true" && "$build_image" == "true" ]]; then
  echo "--registry-images cannot be combined with --build." >&2
  exit 1
fi

if [[ "$registry_images" == "true" ]]; then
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
fi

if [[ -z "$campaign_id" ]]; then
  campaign_id="$(date +%F)-campaign"
fi

if [[ "$results_root" = /* ]]; then
  results_root_abs="$results_root"
else
  results_root_abs="$repo_root/$results_root"
fi

compose_files=(-f compose.yaml)
if [[ "$registry_images" == "true" ]]; then
  compose_files+=(-f compose.registry.yaml)
fi
compose_files+=(-f compose.benchmark.yaml)

run_dir="$results_root_abs/$campaign_id/$scenario/$variant/repeat-$(printf '%02d' "$repeat_number")"
if [[ -d "$run_dir" && -n "$(find "$run_dir" -mindepth 1 -maxdepth 1 -print -quit 2>/dev/null || true)" ]]; then
  echo "Run directory already exists and is not empty: $run_dir" >&2
  exit 1
fi
mkdir -p "$run_dir"

resolve_scenario
resolve_variant
resolve_dependency_services
resolve_generator_defaults
resolve_reactive_runtime_tuning

run_id="${scenario}-${variant}-repeat-$(printf '%02d' "$repeat_number")"
metadata_abs="$run_dir/run-metadata.json"
startup_result_rel="none"
k6_summary_rel="none"
memory_summary_rel="none"
memory_samples_rel="none"
startup_managed_cleanup="false"
container_state_captured="false"
metadata_written="false"

trap cleanup EXIT INT TERM

require_command python3
require_command docker

if [[ "$scenario" != "scenario-01-startup" ]]; then
  require_command k6
  require_command curl
fi

verbose_log "Starting run $run_id"
verbose_log "Scenario: $scenario"
verbose_log "Variant: $variant"
verbose_log "Results directory: $run_dir"
verbose_log "Compose service: $app_service"
verbose_log "Base URL: $base_url"
verbose_log "Registry images: $registry_images"

if [[ "$build_image" == "true" ]]; then
  run_logged_step "$run_dir/build.log" \
    "Building image for $app_service (log: $run_dir/build.log)" \
    compose build "$app_service"
fi

if [[ "$scenario" == "scenario-01-startup" ]]; then
  startup_abs="$run_dir/startup.json"
  startup_log_abs="$run_dir/startup-harness.log"
  startup_managed_cleanup="true"

  run_logged_step_with_registry_retry "$startup_log_abs" \
    "Measuring startup for $app_service (log: $startup_log_abs)" \
    run_in_repo \
    bash benchmark/startup/measure-startup.sh \
      --url "$base_url" \
      --detached \
      --rss-container "$container_name" \
      --cwd "$repo_root" \
      --cleanup-command "docker compose $(compose_command_args | xargs) stop $app_service" \
      --out "$startup_abs" \
      -- docker compose "${compose_files[@]}" --profile "$compose_profile" up -d "$app_service"

  startup_result_rel="$(repo_relative_path "$startup_abs")"
  capture_container_state
  write_metadata
  verbose_log "Startup result written to $startup_abs"
  verbose_log "Metadata written to $metadata_abs"
  exit 0
fi

if [[ "$scenario_group" == "dev" ]]; then
  run_logged_step_with_registry_retry "$run_dir/dependencies.log" \
    "Starting dependencies: ${deps_services[*]} (log: $run_dir/dependencies.log)" \
    compose up -d "${deps_services[@]}"
  run_logged_step "$run_dir/dependencies-ready.log" \
    "Waiting for dependencies readiness (log: $run_dir/dependencies-ready.log)" \
    wait_for_dev_dependencies
  run_logged_step "$run_dir/migrations.log" \
    "Running DB migrations (log: $run_dir/migrations.log)" \
    run_in_repo ./gradlew :db-migrations:run
fi

run_logged_step_with_registry_retry "$run_dir/app-start.log" \
  "Starting benchmarked app $app_service (log: $run_dir/app-start.log)" \
  compose --profile "$compose_profile" up -d "$app_service"

run_logged_step "$run_dir/app-ready.log" \
  "Waiting for benchmarked app readiness (log: $run_dir/app-ready.log)" \
  wait_for_app_readiness

if [[ "$scenario" == "scenario-06-mixed-workload" ]]; then
  run_logged_step "$run_dir/reset-before-smoke.log" \
    "Resetting checkout state before smoke-check (log: $run_dir/reset-before-smoke.log)" \
    reset_checkout
fi

if [[ "$skip_smoke" != "true" ]]; then
  run_logged_step "$run_dir/smoke.txt" \
    "Running smoke-check (log: $run_dir/smoke.txt)" \
    run_in_repo bash benchmark/smoke/verify-variant.sh \
      --base-url "$base_url" \
      --scenario "$smoke_scenario" \
      --expected-mode "$expected_mode"
fi

if [[ "$scenario" == "scenario-06-mixed-workload" ]]; then
  run_logged_step "$run_dir/reset-before-measure.log" \
    "Resetting checkout state before measured run (log: $run_dir/reset-before-measure.log)" \
    reset_checkout
fi

k6_summary_abs="$run_dir/k6-summary.json"
k6_log_abs="$run_dir/k6.log"
k6_warmup_log_abs="$run_dir/k6-warmup.log"
memory_summary_abs="$run_dir/memory-summary.json"
memory_samples_abs="$run_dir/memory-samples.csv"

if [[ "$scenario" == "scenario-06-mixed-workload" && "$generator_mode" == "throughput" ]]; then
  throughput_warmup_iterations="$(generator_env_value WARMUP_ITERATIONS 0)"
  if (( throughput_warmup_iterations > 0 )); then
    build_k6_command "none" \
      "VUS=$(generator_env_value WARMUP_VUS 10)" \
      "ITERATIONS=$throughput_warmup_iterations" \
      "WARMUP_ITERATIONS=0" \
      "WARMUP_MAX_DURATION_SECONDS=0" \
      "MAX_DURATION_SECONDS=$(generator_env_value WARMUP_MAX_DURATION_SECONDS 30)" \
      "CART_ID_START=$(generator_env_value WARMUP_CART_ID_START 1501)" \
      "CART_ID_END=$(generator_env_value WARMUP_CART_ID_END 1600)"
    k6_warmup_command=("${built_k6_command[@]}")
  else
    k6_warmup_command=()
  fi

  build_k6_command "$k6_summary_abs" \
    "WARMUP_ITERATIONS=0" \
    "WARMUP_MAX_DURATION_SECONDS=0"
  k6_command=("${built_k6_command[@]}")
elif [[ "$generator_warmup" != "none" ]]; then
  timed_warmup_seconds="$(generator_env_value WARMUP_SECONDS 0)"
  if (( timed_warmup_seconds > 0 )); then
    build_k6_command "none" \
      "VUS=$(generator_env_value WARMUP_VUS 1)" \
      "TEST_SECONDS=$timed_warmup_seconds" \
      "WARMUP_SECONDS=0"
    k6_warmup_command=("${built_k6_command[@]}")
  else
    k6_warmup_command=()
  fi

  build_k6_command "$k6_summary_abs" \
    "WARMUP_SECONDS=0"
  k6_command=("${built_k6_command[@]}")
else
  build_k6_command "$k6_summary_abs"
  k6_command=("${built_k6_command[@]}")
  k6_warmup_command=()
fi

if [[ "${#k6_warmup_command[@]}" -gt 0 ]]; then
  run_logged_step "$k6_warmup_log_abs" \
    "Running k6 warmup outside measured summary (log: $k6_warmup_log_abs)" \
    run_in_repo "${k6_warmup_command[@]}"
fi

if [[ "$skip_memory" == "true" ]]; then
  run_logged_step "$k6_log_abs" \
    "Running k6 workload without memory harness (log: $k6_log_abs)" \
    run_in_repo "${k6_command[@]}"
else
  run_logged_step "$run_dir/memory-harness.log" \
    "Running memory harness and k6 workload (log: $run_dir/memory-harness.log, k6 log: $k6_log_abs)" \
    run_in_repo \
    bash benchmark/memory/measure-steady-state.sh \
      --rss-container "$container_name" \
      --sample-interval-ms "$sample_interval_ms" \
      --warmup-seconds "$memory_warmup_seconds" \
      --cwd "$repo_root" \
      --samples-out "$memory_samples_abs" \
      --summary-out "$memory_summary_abs" \
      --command-log-out "$k6_log_abs" \
      -- "${k6_command[@]}"
  memory_summary_rel="$(repo_relative_path "$memory_summary_abs")"
  memory_samples_rel="$(repo_relative_path "$memory_samples_abs")"
fi

k6_summary_rel="$(repo_relative_path "$k6_summary_abs")"
capture_container_state
write_metadata
verbose_log "k6 summary written to $k6_summary_abs"
if [[ "$skip_memory" != "true" ]]; then
  verbose_log "Memory summary written to $memory_summary_abs"
fi
verbose_log "Metadata written to $metadata_abs"
verbose_log "Finished run $run_id"
