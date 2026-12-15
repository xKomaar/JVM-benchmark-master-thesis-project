#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/write-run-metadata.sh \
    --scenario scenario-03-http-fanout \
    --application app-servlet \
    --runtime jvm \
    --concurrency-model platform \
    --profiles dev,platform \
    --compose-service app-servlet-platform \
    --cpu-limit 1.0 \
    --memory-limit 768m \
    [--campaign-id 2026-03-28-campaign] \
    [--run-id scenario-03-http-fanout-servlet-platform-jvm-repeat-01] \
    [--repeat 1] \
    [--tomcat-worker-threads 20] \
    [--jdbc-pool-max-size 10] \
    [--r2dbc-pool-max-size none] \
    [--reactive-server-io-worker-count none] \
    [--reactive-workload-scheduler-parallelism none] \
    [--upstream-transport jdk-http-client-http1.1] \
    [--upstream-connect-timeout-ms 3000] \
    [--jvm-gc G1] \
    [--jvm-java-tool-options -XX:+UseG1GC] \
    [--jvm-xms not-set] \
    [--jvm-xmx not-set] \
    [--jvm-runtime-base-image eclipse-temurin:25-jre] \
    [--native-build-strategy gradle-nativeCompile-default-config] \
    [--native-builder-image ghcr.io/graalvm/native-image-community:25] \
    [--native-runtime-base-image ubuntu:24.04] \
    [--image-source local-build|registry] \
    [--image-registry ghcr.io/michalniebrzydowski/thesis-bench] \
    [--image-tag latest] \
    [--generator-mode throughput] \
    [--generator-warmup 15s] \
    [--generator-duration 60s] \
    [--generator-vus 50] \
    [--generator-iterations none] \
    [--generator-warmup-vus 5] \
    [--generator-warmup-iterations none] \
    [--generator-max-duration 300s] \
    [--generator-warmup-max-duration 30s] \
    [--generator-env KEY=VALUE] \
    [--startup-result results/.../startup.json] \
    [--k6-summary results/.../k6-summary.json] \
    [--steady-state-memory-summary results/.../memory-summary.json] \
    [--steady-state-memory-samples results/.../memory-samples.csv] \
    [--commit <sha>] \
    [--executed-at 2026-03-27T12:00:00+01:00] \
    [--notes "Optional note"] \
    [--out results/.../run-metadata.json]

Nullable fields accept: none, null, or empty value omission.
Repeat --generator-env to persist the exact k6 env used for the run.
When --commit is omitted, the script tries to read the current Git HEAD.
When --executed-at is omitted, the script writes the current local timestamp.
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

normalize_nullable() {
  local value="${1:-}"
  if [[ -z "$value" || "$value" == "none" || "$value" == "null" ]]; then
    printf ''
    return
  fi

  printf '%s' "$value"
}

require_command python3

scenario=""
application=""
runtime=""
concurrency_model=""
profiles=""
compose_service=""
cpu_limit=""
memory_limit=""
campaign_id=""
run_id=""
repeat_number=""
tomcat_worker_threads=""
jdbc_pool_max_size=""
r2dbc_pool_max_size=""
reactive_workload_scheduler_parallelism=""
reactive_server_io_worker_count=""
upstream_transport=""
upstream_connect_timeout_ms=""
jvm_gc=""
jvm_java_tool_options=""
jvm_xms=""
jvm_xmx=""
jvm_runtime_base_image=""
native_build_strategy=""
native_builder_image=""
native_runtime_base_image=""
image_source=""
image_registry=""
image_tag=""
generator_mode=""
generator_warmup=""
generator_duration=""
generator_vus=""
generator_iterations=""
generator_warmup_vus=""
generator_warmup_iterations=""
generator_max_duration=""
generator_warmup_max_duration=""
generator_env_entries=()
startup_result=""
k6_summary=""
steady_state_memory_summary=""
steady_state_memory_samples=""
commit=""
executed_at=""
notes=""
output_path=""

while (($# > 0)); do
  case "$1" in
    --scenario)
      scenario="$2"
      shift 2
      ;;
    --application)
      application="$2"
      shift 2
      ;;
    --runtime)
      runtime="$2"
      shift 2
      ;;
    --concurrency-model)
      concurrency_model="$2"
      shift 2
      ;;
    --profiles)
      profiles="$2"
      shift 2
      ;;
    --compose-service)
      compose_service="$2"
      shift 2
      ;;
    --cpu-limit)
      cpu_limit="$2"
      shift 2
      ;;
    --memory-limit)
      memory_limit="$2"
      shift 2
      ;;
    --campaign-id)
      campaign_id="$2"
      shift 2
      ;;
    --run-id)
      run_id="$2"
      shift 2
      ;;
    --repeat)
      repeat_number="$2"
      shift 2
      ;;
    --tomcat-worker-threads)
      tomcat_worker_threads="$2"
      shift 2
      ;;
    --jdbc-pool-max-size)
      jdbc_pool_max_size="$2"
      shift 2
      ;;
    --r2dbc-pool-max-size)
      r2dbc_pool_max_size="$2"
      shift 2
      ;;
    --reactive-workload-scheduler-parallelism)
      reactive_workload_scheduler_parallelism="$2"
      shift 2
      ;;
    --reactive-server-io-worker-count)
      reactive_server_io_worker_count="$2"
      shift 2
      ;;
    --upstream-transport)
      upstream_transport="$2"
      shift 2
      ;;
    --upstream-connect-timeout-ms)
      upstream_connect_timeout_ms="$2"
      shift 2
      ;;
    --jvm-gc)
      jvm_gc="$2"
      shift 2
      ;;
    --jvm-java-tool-options)
      jvm_java_tool_options="$2"
      shift 2
      ;;
    --jvm-xms)
      jvm_xms="$2"
      shift 2
      ;;
    --jvm-xmx)
      jvm_xmx="$2"
      shift 2
      ;;
    --jvm-runtime-base-image)
      jvm_runtime_base_image="$2"
      shift 2
      ;;
    --native-build-strategy)
      native_build_strategy="$2"
      shift 2
      ;;
    --native-builder-image)
      native_builder_image="$2"
      shift 2
      ;;
    --native-runtime-base-image)
      native_runtime_base_image="$2"
      shift 2
      ;;
    --image-source)
      image_source="$2"
      shift 2
      ;;
    --image-registry)
      image_registry="$2"
      shift 2
      ;;
    --image-tag)
      image_tag="$2"
      shift 2
      ;;
    --generator-mode)
      generator_mode="$2"
      shift 2
      ;;
    --generator-warmup)
      generator_warmup="$2"
      shift 2
      ;;
    --generator-duration)
      generator_duration="$2"
      shift 2
      ;;
    --generator-vus)
      generator_vus="$2"
      shift 2
      ;;
    --generator-iterations)
      generator_iterations="$2"
      shift 2
      ;;
    --generator-warmup-vus)
      generator_warmup_vus="$2"
      shift 2
      ;;
    --generator-warmup-iterations)
      generator_warmup_iterations="$2"
      shift 2
      ;;
    --generator-max-duration)
      generator_max_duration="$2"
      shift 2
      ;;
    --generator-warmup-max-duration)
      generator_warmup_max_duration="$2"
      shift 2
      ;;
    --generator-env)
      generator_env_entries+=("$2")
      shift 2
      ;;
    --startup-result)
      startup_result="$2"
      shift 2
      ;;
    --k6-summary)
      k6_summary="$2"
      shift 2
      ;;
    --steady-state-memory-summary)
      steady_state_memory_summary="$2"
      shift 2
      ;;
    --steady-state-memory-samples)
      steady_state_memory_samples="$2"
      shift 2
      ;;
    --commit)
      commit="$2"
      shift 2
      ;;
    --executed-at)
      executed_at="$2"
      shift 2
      ;;
    --notes)
      notes="$2"
      shift 2
      ;;
    --out)
      output_path="$2"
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

if [[ -z "$scenario" || -z "$application" || -z "$runtime" || -z "$concurrency_model" || -z "$compose_service" || -z "$cpu_limit" || -z "$memory_limit" ]]; then
  echo "Missing one of the required arguments." >&2
  usage
  exit 1
fi

if [[ -z "$commit" ]]; then
  commit="$(git rev-parse HEAD 2>/dev/null || true)"
fi

if [[ -z "$executed_at" ]]; then
  executed_at="$(python3 - <<'PY'
from datetime import datetime

print(datetime.now().astimezone().isoformat(timespec="seconds"))
PY
)"
fi

generator_env_lines="$(printf '%s\n' "${generator_env_entries[@]}")"

generator_env_json="$(GENERATOR_ENV_LINES="$generator_env_lines" python3 - <<'PY'
import json
import os

entries = [line.strip() for line in os.environ["GENERATOR_ENV_LINES"].splitlines() if line.strip()]
payload = {}
for entry in entries:
    if "=" not in entry:
        raise SystemExit(f"Invalid --generator-env value: {entry!r}. Expected KEY=VALUE.")
    key, value = entry.split("=", 1)
    payload[key] = value

print(json.dumps(payload))
PY
)"

emit_metadata() {
  local payload

  payload="$(
  PROFILES="$profiles" \
  SCENARIO="$scenario" \
  APPLICATION="$application" \
  RUNTIME="$runtime" \
  CONCURRENCY_MODEL="$concurrency_model" \
  COMPOSE_SERVICE="$compose_service" \
  CPU_LIMIT="$cpu_limit" \
  MEMORY_LIMIT="$memory_limit" \
  CAMPAIGN_ID="$(normalize_nullable "$campaign_id")" \
  RUN_ID="$(normalize_nullable "$run_id")" \
  REPEAT_NUMBER="$(normalize_nullable "$repeat_number")" \
  TOMCAT_WORKER_THREADS="$(normalize_nullable "$tomcat_worker_threads")" \
  JDBC_POOL_MAX_SIZE="$(normalize_nullable "$jdbc_pool_max_size")" \
  R2DBC_POOL_MAX_SIZE="$(normalize_nullable "$r2dbc_pool_max_size")" \
  REACTIVE_SERVER_IO_WORKER_COUNT="$(normalize_nullable "$reactive_server_io_worker_count")" \
  REACTIVE_WORKLOAD_SCHEDULER_PARALLELISM="$(normalize_nullable "$reactive_workload_scheduler_parallelism")" \
  UPSTREAM_TRANSPORT="$(normalize_nullable "$upstream_transport")" \
  UPSTREAM_CONNECT_TIMEOUT_MS="$(normalize_nullable "$upstream_connect_timeout_ms")" \
  JVM_GC="$(normalize_nullable "$jvm_gc")" \
  JVM_JAVA_TOOL_OPTIONS="$(normalize_nullable "$jvm_java_tool_options")" \
  JVM_XMS="$(normalize_nullable "$jvm_xms")" \
  JVM_XMX="$(normalize_nullable "$jvm_xmx")" \
  JVM_RUNTIME_BASE_IMAGE="$(normalize_nullable "$jvm_runtime_base_image")" \
  NATIVE_BUILD_STRATEGY="$(normalize_nullable "$native_build_strategy")" \
  NATIVE_BUILDER_IMAGE="$(normalize_nullable "$native_builder_image")" \
  NATIVE_RUNTIME_BASE_IMAGE="$(normalize_nullable "$native_runtime_base_image")" \
  IMAGE_SOURCE="$(normalize_nullable "$image_source")" \
  IMAGE_REGISTRY="$(normalize_nullable "$image_registry")" \
  IMAGE_TAG="$(normalize_nullable "$image_tag")" \
  GENERATOR_MODE="$(normalize_nullable "$generator_mode")" \
  GENERATOR_WARMUP="$(normalize_nullable "$generator_warmup")" \
  GENERATOR_DURATION="$(normalize_nullable "$generator_duration")" \
  GENERATOR_VUS="$(normalize_nullable "$generator_vus")" \
  GENERATOR_ITERATIONS="$(normalize_nullable "$generator_iterations")" \
  GENERATOR_WARMUP_VUS="$(normalize_nullable "$generator_warmup_vus")" \
  GENERATOR_WARMUP_ITERATIONS="$(normalize_nullable "$generator_warmup_iterations")" \
  GENERATOR_MAX_DURATION="$(normalize_nullable "$generator_max_duration")" \
  GENERATOR_WARMUP_MAX_DURATION="$(normalize_nullable "$generator_warmup_max_duration")" \
  GENERATOR_ENV_JSON="$generator_env_json" \
  STARTUP_RESULT="$(normalize_nullable "$startup_result")" \
  K6_SUMMARY="$(normalize_nullable "$k6_summary")" \
  STEADY_STATE_MEMORY_SUMMARY="$(normalize_nullable "$steady_state_memory_summary")" \
  STEADY_STATE_MEMORY_SAMPLES="$(normalize_nullable "$steady_state_memory_samples")" \
  COMMIT_SHA="$(normalize_nullable "$commit")" \
  EXECUTED_AT="$executed_at" \
  RUN_NOTES="$notes" \
  python3 - <<'PY'
import json
import os


def nullable_int(name):
    value = os.environ.get(name, "").strip()
    return int(value) if value else None


def nullable_str(name):
    value = os.environ.get(name, "").strip()
    return value or None


profiles = [part.strip() for part in os.environ["PROFILES"].split(",") if part.strip()]

payload = {
    "campaign": {
        "id": nullable_str("CAMPAIGN_ID"),
        "runId": nullable_str("RUN_ID"),
        "repeat": nullable_int("REPEAT_NUMBER"),
    },
    "scenario": os.environ["SCENARIO"],
    "variant": {
        "application": os.environ["APPLICATION"],
        "runtime": os.environ["RUNTIME"],
        "concurrencyModel": os.environ["CONCURRENCY_MODEL"],
        "profiles": profiles,
        "composeService": os.environ["COMPOSE_SERVICE"],
    },
    "environment": {
        "cpuLimit": os.environ["CPU_LIMIT"],
        "memoryLimit": os.environ["MEMORY_LIMIT"],
        "tomcatWorkerThreads": nullable_int("TOMCAT_WORKER_THREADS"),
        "jdbcPoolMaxSize": nullable_int("JDBC_POOL_MAX_SIZE"),
        "r2dbcPoolMaxSize": nullable_int("R2DBC_POOL_MAX_SIZE"),
        "reactiveServerIoWorkerCount": nullable_int("REACTIVE_SERVER_IO_WORKER_COUNT"),
        "reactiveWorkloadSchedulerParallelism": nullable_int("REACTIVE_WORKLOAD_SCHEDULER_PARALLELISM"),
        "upstreamTransport": nullable_str("UPSTREAM_TRANSPORT"),
        "upstreamConnectTimeoutMs": nullable_int("UPSTREAM_CONNECT_TIMEOUT_MS"),
        "jvmGc": nullable_str("JVM_GC"),
        "jvmJavaToolOptions": nullable_str("JVM_JAVA_TOOL_OPTIONS"),
        "jvmXms": nullable_str("JVM_XMS"),
        "jvmXmx": nullable_str("JVM_XMX"),
        "jvmRuntimeBaseImage": nullable_str("JVM_RUNTIME_BASE_IMAGE"),
        "nativeBuildStrategy": nullable_str("NATIVE_BUILD_STRATEGY"),
        "nativeBuilderImage": nullable_str("NATIVE_BUILDER_IMAGE"),
        "nativeRuntimeBaseImage": nullable_str("NATIVE_RUNTIME_BASE_IMAGE"),
        "imageSource": nullable_str("IMAGE_SOURCE"),
        "imageRegistry": nullable_str("IMAGE_REGISTRY"),
        "imageTag": nullable_str("IMAGE_TAG"),
    },
    "generator": {
        "mode": nullable_str("GENERATOR_MODE"),
        "warmup": nullable_str("GENERATOR_WARMUP"),
        "duration": nullable_str("GENERATOR_DURATION"),
        "vus": nullable_int("GENERATOR_VUS"),
        "iterations": nullable_int("GENERATOR_ITERATIONS"),
        "warmupVus": nullable_int("GENERATOR_WARMUP_VUS"),
        "warmupIterations": nullable_int("GENERATOR_WARMUP_ITERATIONS"),
        "maxDuration": nullable_str("GENERATOR_MAX_DURATION"),
        "warmupMaxDuration": nullable_str("GENERATOR_WARMUP_MAX_DURATION"),
        "env": json.loads(os.environ["GENERATOR_ENV_JSON"]),
    },
    "artifacts": {
        "startupResult": nullable_str("STARTUP_RESULT"),
        "k6Summary": nullable_str("K6_SUMMARY"),
        "steadyStateMemorySummary": nullable_str("STEADY_STATE_MEMORY_SUMMARY"),
        "steadyStateMemorySamples": nullable_str("STEADY_STATE_MEMORY_SAMPLES"),
    },
    "run": {
        "commit": nullable_str("COMMIT_SHA"),
        "executedAt": os.environ["EXECUTED_AT"],
        "notes": os.environ["RUN_NOTES"] or None,
    },
}

print(json.dumps(payload, indent=2))
PY
)"

  if [[ -n "$output_path" ]]; then
    mkdir -p "$(dirname "$output_path")"
    printf '%s\n' "$payload" >"$output_path"
  else
    printf '%s\n' "$payload"
  fi
}

emit_metadata
