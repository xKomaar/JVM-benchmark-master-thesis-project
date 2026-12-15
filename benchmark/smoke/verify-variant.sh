#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/smoke/verify-variant.sh \
    --base-url http://localhost:8080 \
    --scenario startup|db-io|http-fanout|cpu-bound|memory-bound|mixed \
    [--expected-mode platform|virtual|reactive] \
    [--cart-id 1501] \
    [--customer-id 1] \
    [--currency PLN]

Notes:
  - The script always checks /actuator/health and /health/ready first.
  - Scenario "startup" expects the minimal slice and verifies that /compute/hash
    and /memory/transform are not exposed.
  - Scenario "mixed" consumes the selected cartId. Run reset-checkout after a
    successful smoke check if you plan to benchmark the checkout flow next.
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

request_json() {
  local method="$1"
  local path="$2"
  local body="${3:-}"

  if [[ "$method" == "GET" ]]; then
    curl --silent --show-error --location \
      --write-out $'\n%{http_code}' \
      "${base_url}${path}"
    return
  fi

  curl --silent --show-error --location \
    --header 'Content-Type: application/json' \
    --request "$method" \
    --data "$body" \
    --write-out $'\n%{http_code}' \
    "${base_url}${path}"
}

assert_status() {
  local label="$1"
  local expected="$2"
  local response="$3"
  local status

  status="$(printf '%s' "$response" | tail -n 1)"
  if [[ "$status" != "$expected" ]]; then
    echo "$label failed: expected HTTP $expected but got $status" >&2
    printf '%s\n' "$response" | sed '$d' >&2
    exit 1
  fi
}

assert_json_field() {
  local response="$1"
  local field_path="$2"
  local expected="$3"

  RESPONSE_BODY="$(printf '%s' "$response" | sed '$d')" \
  FIELD_PATH="$field_path" \
  EXPECTED_VALUE="$expected" \
  python3 - <<'PY'
import json
import os
import sys

body = os.environ["RESPONSE_BODY"]
field_path = os.environ["FIELD_PATH"]
expected = os.environ["EXPECTED_VALUE"]

payload = json.loads(body)
value = payload
for part in field_path.split("."):
    if isinstance(value, list):
        value = value[int(part)]
    else:
        value = value[part]

if str(value) != expected:
    print(f"Expected {field_path}={expected!r} but got {value!r}", file=sys.stderr)
    sys.exit(1)
PY
}

base_url=""
scenario=""
expected_mode=""
cart_id="1501"
customer_id=""
currency="PLN"

while (($# > 0)); do
  case "$1" in
    --base-url)
      base_url="$2"
      shift 2
      ;;
    --scenario)
      scenario="$2"
      shift 2
      ;;
    --expected-mode)
      expected_mode="$2"
      shift 2
      ;;
    --cart-id)
      cart_id="$2"
      shift 2
      ;;
    --customer-id)
      customer_id="$2"
      shift 2
      ;;
    --currency)
      currency="$2"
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

if [[ -z "$base_url" || -z "$scenario" ]]; then
  usage
  exit 1
fi

require_command curl
require_command python3

if [[ -z "$customer_id" ]]; then
  customer_id="$(python3 - "$cart_id" <<'PY'
import sys

cart_id = int(sys.argv[1])
normalized = ((cart_id - 1001) % 100 + 100) % 100
print(normalized + 1)
PY
)"
fi

health_response="$(request_json GET /actuator/health)"
assert_status "Actuator health" "200" "$health_response"

ready_response="$(request_json GET /health/ready)"
assert_status "Ready endpoint" "200" "$ready_response"

if [[ -n "$expected_mode" ]]; then
  assert_json_field "$ready_response" "mode" "$expected_mode"
fi

case "$scenario" in
  startup)
    hash_response="$(request_json POST /compute/hash '{"algorithm":"SHA-256","payloadSizeKb":8,"iterations":10}')"
    assert_status "Startup slice hash endpoint" "404" "$hash_response"

    memory_response="$(request_json POST /memory/transform '{"topN":1,"records":[]}' )"
    assert_status "Startup slice memory endpoint" "404" "$memory_response"
    ;;
  db-io|db)
    account_response="$(request_json GET /accounts/1/summary)"
    assert_status "DB I/O account summary" "200" "$account_response"
    assert_json_field "$account_response" "accountId" "1"
    ;;
  http-fanout|http)
    offer_response="$(request_json GET '/offers/aggregate?productId=A')"
    assert_status "HTTP fan-out aggregate" "200" "$offer_response"
    assert_json_field "$offer_response" "partialFailure" "False"
    ;;
  cpu-bound|cpu)
    cpu_response="$(request_json POST /compute/hash '{"algorithm":"SHA-256","payloadSizeKb":8,"iterations":250}')"
    assert_status "CPU-bound hash endpoint" "200" "$cpu_response"
    if [[ -n "$expected_mode" ]]; then
      assert_json_field "$cpu_response" "threadModel" "$expected_mode"
    fi
    ;;
  memory-bound|memory)
    memory_response="$(request_json POST /memory/transform '{"topN":1,"records":[{"id":1,"category":"BOOKS","region":"EU","amount":120.50,"quantity":2,"active":true,"eventTime":"2026-03-01T10:15:30Z","tags":["promo"],"attributes":{"channel":"mobile"}},{"id":2,"category":"BOOKS","region":"EU","amount":40.00,"quantity":1,"active":true,"eventTime":"2026-03-02T10:15:30Z","tags":["promo"],"attributes":{"channel":"web"}}]}')"
    assert_status "Memory-bound transform endpoint" "200" "$memory_response"
    assert_json_field "$memory_response" "inputRecords" "2"
    if [[ -n "$expected_mode" ]]; then
      assert_json_field "$memory_response" "threadModel" "$expected_mode"
    fi
    ;;
  mixed|scenario-06|checkout)
    checkout_response="$(request_json POST /orders/checkout "{\"customerId\":${customer_id},\"cartId\":${cart_id},\"currency\":\"${currency}\"}")"
    assert_status "Mixed workload checkout" "201" "$checkout_response"
    if [[ -n "$expected_mode" ]]; then
      assert_json_field "$checkout_response" "threadModel" "$expected_mode"
    fi
    ;;
  *)
    echo "Unsupported scenario: $scenario" >&2
    usage
    exit 1
    ;;
esac

echo "Smoke check passed for scenario '$scenario' at $base_url"
