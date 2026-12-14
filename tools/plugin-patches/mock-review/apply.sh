#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PLUGIN_DIR="${MOCK_REVIEW_PLUGIN_DIR:-$HOME/.hermes/plugins/mock-review}"

if [[ ! -d "$PLUGIN_DIR/.git" ]]; then
  echo "mock-review plugin git checkout not found at $PLUGIN_DIR" >&2
  exit 2
fi

shopt -s nullglob
PATCHES=("$SCRIPT_DIR"/*.patch)
if [[ ${#PATCHES[@]} -eq 0 ]]; then
  echo "No patch files found in $SCRIPT_DIR" >&2
  exit 2
fi

status=0
for PATCH_FILE in "${PATCHES[@]}"; do
  NAME="$(basename "$PATCH_FILE")"
  if git -C "$PLUGIN_DIR" apply --reverse --check "$PATCH_FILE" 2>/dev/null; then
    echo "$NAME: already-applied"
  elif git -C "$PLUGIN_DIR" apply --check "$PATCH_FILE" 2>/dev/null; then
    git -C "$PLUGIN_DIR" apply "$PATCH_FILE"
    echo "$NAME: applied"
  else
    echo "$NAME: conflict — does not apply cleanly to $PLUGIN_DIR (check graft specs in $SCRIPT_DIR)" >&2
    status=1
  fi
done

exit "$status"
