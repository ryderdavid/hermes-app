#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PLUGIN_DIR="${MOCK_REVIEW_PLUGIN_DIR:-$HOME/.hermes/plugins/mock-review}"
PATCH_FILE="$SCRIPT_DIR/board-wake-copy.patch"

if [[ ! -d "$PLUGIN_DIR/.git" ]]; then
  echo "mock-review plugin git checkout not found at $PLUGIN_DIR" >&2
  exit 2
fi

if [[ ! -f "$PATCH_FILE" ]]; then
  echo "Patch file not found at $PATCH_FILE" >&2
  exit 2
fi

if git -C "$PLUGIN_DIR" apply --reverse --check "$PATCH_FILE" 2>/dev/null; then
  echo "already-applied"
  exit 0
fi

if git -C "$PLUGIN_DIR" apply --check "$PATCH_FILE" 2>/dev/null; then
  git -C "$PLUGIN_DIR" apply "$PATCH_FILE"
  echo "applied"
  exit 0
fi

echo "conflict: $PATCH_FILE does not apply cleanly to $PLUGIN_DIR (read $SCRIPT_DIR/graft.md to re-port)" >&2
exit 1
