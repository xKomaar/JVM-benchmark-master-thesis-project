#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/pull-registry-images.sh \
    --image-tag v1.0.1 \
    [--image-registry ghcr.io/michalniebrzydowski/thesis-bench] \
    [--skip-gradle-warmup]

Environment:
  IMAGE_TAG       Release image tag, e.g. v1.0.1. Required unless --image-tag is set.
  IMAGE_REGISTRY  Benchmark app image registry prefix.
                  Defaults to ghcr.io/michalniebrzydowski/thesis-bench.

Notes:
  - Pulls every image referenced by the registry Compose config, including postgres.
  - Warms up the Gradle wrapper with ./gradlew --version unless skipped.
  - Fails on the first missing image or authorization problem.
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

validate_image_tag() {
  if [[ -z "$image_tag" ]]; then
    echo "IMAGE_TAG is required, e.g. --image-tag v1.0.1 or export IMAGE_TAG=v1.0.1." >&2
    exit 1
  fi
  if [[ "$image_tag" == "latest" ]]; then
    echo "IMAGE_TAG=latest is not allowed; use a release tag, e.g. v1.0.1." >&2
    exit 1
  fi
  if [[ ! "$image_tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "IMAGE_TAG must use vMAJOR.MINOR.PATCH format, got: $image_tag" >&2
    exit 1
  fi
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
image_tag="${IMAGE_TAG:-}"
image_registry="${IMAGE_REGISTRY:-ghcr.io/michalniebrzydowski/thesis-bench}"
gradle_warmup="true"

while (($# > 0)); do
  case "$1" in
    --image-tag)
      image_tag="$2"
      shift 2
      ;;
    --image-registry)
      image_registry="$2"
      shift 2
      ;;
    --skip-gradle-warmup)
      gradle_warmup="false"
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

require_command docker
validate_image_tag

export IMAGE_TAG="$image_tag"
export IMAGE_REGISTRY="$image_registry"

all_image_file="$(mktemp)"
image_file="$(mktemp)"
trap 'rm -f "$all_image_file" "$image_file"' EXIT

(
  cd "$repo_root"
  docker compose --profile '*' \
    -f compose.yaml \
    -f compose.registry.yaml \
    -f compose.benchmark.yaml \
    config --images
) >"$all_image_file"

sort -u "$all_image_file" >"$image_file"

if [[ ! -s "$image_file" ]]; then
  echo "No images found in the registry Compose config." >&2
  exit 1
fi

echo "Pulling Compose images:"
echo "  app registry: $image_registry"
echo "  app tag:      $image_tag"
echo

while IFS= read -r image; do
  echo "Pulling $image"
  docker pull "$image"
done <"$image_file"

echo
echo "All Compose images pulled successfully."

if [[ "$gradle_warmup" == "true" ]]; then
  echo
  echo "Warming up Gradle wrapper:"
  (
    cd "$repo_root"
    ./gradlew --version
  )
  echo
  echo "Gradle wrapper is ready."
fi
