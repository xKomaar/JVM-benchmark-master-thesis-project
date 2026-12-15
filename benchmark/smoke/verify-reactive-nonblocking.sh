#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/smoke/verify-reactive-nonblocking.sh

Performs a static safeguard check of app-reactive/src/main/java. The check
fails when explicit blocking APIs or blocking Reactor terminal operations are
found in production code. It also verifies that the expected WebClient/R2DBC
building blocks are present.

This is a source-level guard, not proof that every library or runtime path is
non-blocking under all conditions.
EOF
}

if (($# > 0)); then
  case "$1" in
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
fi

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
source_dir="$repo_root/app-reactive/src/main/java"

if [[ ! -d "$source_dir" ]]; then
  echo "Reactive source directory does not exist: $source_dir" >&2
  exit 1
fi

search_source() {
  local pattern="$1"
  if command -v rg >/dev/null 2>&1; then
    rg -n --glob '*.java' "$pattern" "$source_dir"
  else
    grep -R -n -E --include='*.java' "$pattern" "$source_dir"
  fi
}

source_has_pattern() {
  local pattern="$1"
  if command -v rg >/dev/null 2>&1; then
    rg -q --glob '*.java' "$pattern" "$source_dir"
  else
    grep -R -q -E --include='*.java' "$pattern" "$source_dir"
  fi
}

blocking_pattern='\.block(Optional)?[[:space:]]*\(|Thread\.sleep[[:space:]]*\(|CompletableFuture[^;]*\.get[[:space:]]*\(|toFuture[[:space:]]*\(\)[[:space:]]*\.get[[:space:]]*\(|RestTemplate|RestClient|JdbcTemplate|java\.sql\.'

if search_source "$blocking_pattern"; then
  echo "Explicit blocking API usage found in reactive production code." >&2
  exit 1
fi

required_patterns=(
  'WebClient'
  'JdkClientHttpConnector'
  'DatabaseClient'
)

for pattern in "${required_patterns[@]}"; do
  if ! source_has_pattern "$pattern"; then
    echo "Expected reactive building block not found: $pattern" >&2
    exit 1
  fi
done

echo "Reactive production code passed the static non-blocking safeguard check."
