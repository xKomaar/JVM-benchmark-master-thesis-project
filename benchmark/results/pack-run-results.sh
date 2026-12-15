#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash benchmark/results/pack-run-results.sh \
    --run-dir results/2026-04-21-1955-pilot \
    [--out results/2026-04-21-1955-pilot.txt] \
    [--include-logs]

Notes:
  - Packs value-bearing result files into one text file.
  - By default includes run-metadata.json, startup.json, k6-summary.json,
    memory-summary.json, memory-samples.csv, JMH and pinning summary artifacts.
  - Use --include-logs to include every regular file from the run directory.
  - Each file is preceded by a header with its relative path and size.
  - The output file is excluded if it is inside the packed run directory.
EOF
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
run_dir=""
out=""
include_logs="false"

while (($# > 0)); do
  case "$1" in
    --run-dir)
      run_dir="$2"
      shift 2
      ;;
    --out)
      out="$2"
      shift 2
      ;;
    --include-logs)
      include_logs="true"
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

require_command find
require_command python3

if [[ -z "$run_dir" ]]; then
  echo "--run-dir is required." >&2
  usage
  exit 1
fi

if [[ "$run_dir" = /* ]]; then
  run_dir_abs="$run_dir"
else
  run_dir_abs="$repo_root/$run_dir"
fi

if [[ ! -d "$run_dir_abs" ]]; then
  echo "Run directory does not exist: $run_dir_abs" >&2
  exit 1
fi

if [[ -z "$out" ]]; then
  out="${run_dir_abs%/}.txt"
elif [[ "$out" != /* ]]; then
  out="$repo_root/$out"
fi

mkdir -p "$(dirname "$out")"

RUN_DIR="$run_dir_abs" OUT="$out" INCLUDE_LOGS="$include_logs" python3 - <<'PY'
import os
from pathlib import Path

run_dir = Path(os.environ["RUN_DIR"]).resolve()
out = Path(os.environ["OUT"]).resolve()
include_logs = os.environ["INCLUDE_LOGS"] == "true"
value_file_names = {
    "run-metadata.json",
    "startup.json",
    "k6-summary.json",
    "memory-summary.json",
    "memory-samples.csv",
    "jmh-result.json",
    "pinning-summary.json",
    "pinning-requests.json",
    "jfr-events.txt",
}

files = []
for path in run_dir.rglob("*"):
    if not path.is_file():
        continue
    resolved = path.resolve()
    if resolved == out:
        continue
    if not include_logs and path.name not in value_file_names:
        continue
    files.append(resolved)

files.sort(key=lambda p: p.relative_to(run_dir).as_posix())

with out.open("w", encoding="utf-8", newline="\n") as target:
    target.write("# Packed benchmark run results\n")
    target.write(f"runDir: {run_dir}\n")
    target.write(f"mode: {'all-files' if include_logs else 'value-files'}\n")
    target.write(f"fileCount: {len(files)}\n\n")

    for index, path in enumerate(files, start=1):
        rel = path.relative_to(run_dir).as_posix()
        size = path.stat().st_size
        target.write("=" * 96 + "\n")
        target.write(f"FILE {index}/{len(files)}: {rel}\n")
        target.write(f"SIZE_BYTES: {size}\n")
        target.write("-" * 96 + "\n")
        data = path.read_bytes()
        text = data.decode("utf-8", errors="replace")
        target.write(text)
        if not text.endswith("\n"):
            target.write("\n")
        target.write("\n")

print(f"Packed {len(files)} files into {out}")
PY
