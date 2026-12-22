#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT_DIR/desktopApp/native/auralis-overlay.c"
OUT="$ROOT_DIR/desktopApp/native/auralis-overlay"

if ! pkg-config --exists gtk4 gtk4-layer-shell-0 cairo; then
  echo "Missing dependencies: install gtk4, gtk4-layer-shell-0, and cairo dev packages." >&2
  exit 1
fi

cc -O2 -Wall -Wextra -Werror "$SRC" -o "$OUT" \
  $(pkg-config --cflags --libs gtk4 gtk4-layer-shell-0 cairo) -lm

echo "Built $OUT"
