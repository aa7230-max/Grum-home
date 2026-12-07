#!/bin/sh
# 화면(www)을 안드로이드 앱 안으로 복사해요. (Capacitor CLI 의 `cap sync` 대신 쓰는 4줄)
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$ROOT/android/app/src/main/assets"
rm -rf "$ROOT/android/app/src/main/assets/public"
cp -r "$ROOT/www" "$ROOT/android/app/src/main/assets/public"
cp "$ROOT/capacitor.config.json" "$ROOT/android/app/src/main/assets/capacitor.config.json"
printf '[]\n' > "$ROOT/android/app/src/main/assets/capacitor.plugins.json"
echo "synced: www -> android/app/src/main/assets/public"
du -sh "$ROOT/android/app/src/main/assets/public"
