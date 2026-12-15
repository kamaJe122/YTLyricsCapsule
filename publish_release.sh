#!/usr/bin/env bash
set -euo pipefail

VER_NAME="${1:?Usage: ./publish_release.sh v1.1.0 2 'Release notes'}"
VER_CODE="${2:?Usage: ./publish_release.sh v1.1.0 2 'Release notes'}"
NOTES="${3:-更新版本}"

TAG="${VER_NAME}-b${VER_CODE}"
APK_SRC="app/build/outputs/apk/release/app-release.apk"
APK_OUT="YTLyricsCapsule-${VER_NAME}.apk"

if [ ! -f "$APK_SRC" ]; then
  echo "ERROR: $APK_SRC not found. Run 'gradle assembleRelease' first." >&2
  exit 1
fi

cp "$APK_SRC" "$APK_OUT"

NOTES_FILE=$(mktemp)
trap 'rm -f "$NOTES_FILE"' EXIT
printf '%s\n\n[build:%s]\n' "$NOTES" "$VER_CODE" > "$NOTES_FILE"

if gh release view "$TAG" >/dev/null 2>&1; then
  gh release edit "$TAG" --title "YT 歌詞小膠囊 ${VER_NAME}" --notes-file "$NOTES_FILE"
  gh release upload "$TAG" "${APK_OUT}#${APK_OUT}" --clobber
else
  gh release create "$TAG" "${APK_OUT}#${APK_OUT}" \
    --target main \
    --title "YT 歌詞小膠囊 ${VER_NAME}" \
    --notes-file "$NOTES_FILE"
fi

echo "Published GitHub Release: $TAG ($APK_OUT)"
