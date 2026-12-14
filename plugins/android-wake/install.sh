#!/usr/bin/env bash
set -euo pipefail

SRC_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HERMES_HOME="${HERMES_HOME:-$HOME/.hermes}"
DEST_DIR="$HERMES_HOME/plugins/android-wake"

mkdir -p "$DEST_DIR"
cp "$SRC_DIR/plugin.yaml" "$DEST_DIR/plugin.yaml"
cp "$SRC_DIR/__init__.py" "$DEST_DIR/__init__.py"

echo "Installed android-wake plugin to $DEST_DIR"
