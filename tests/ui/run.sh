#!/bin/sh
# Every bottom sheet must go through AppModalBottomSheet: a bare material3 ModalBottomSheet
# moves on its own when the sheet is almost as tall as the window (see docs/LESSONS.md).
set -eu
cd "$(dirname "$0")/../.."
SRC=app/src/main/java
WRAPPER=$SRC/com/alittlewin/pianolink/ui/AppModalBottomSheet.kt

BARE=$(grep -rnE '(^|[^A-Za-z0-9_])ModalBottomSheet[[:space:]]*\(|^import androidx\.compose\.material3\.ModalBottomSheet([[:space:]]|$)' "$SRC" \
    | grep -v "^$WRAPPER:" || true)
if [ -n "$BARE" ]; then
    echo "FAIL: use AppModalBottomSheet instead of ModalBottomSheet:" >&2
    echo "$BARE" >&2
    exit 1
fi
if ! grep -qF 'contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) }' "$WRAPPER"; then
    echo "FAIL: AppModalBottomSheet must give the content the bottom inset only" >&2
    exit 1
fi
echo "PASS: bottom sheets go through AppModalBottomSheet"
