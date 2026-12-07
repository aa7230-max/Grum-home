#!/bin/sh
# 화면(www)을 안드로이드 앱 안으로 복사해요. (Capacitor CLI 의 `cap sync` 대신 쓰는 4줄)
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
# 앱이 처음 여는 index.html 은 launcher.html 과 같은 화면이에요 (리다이렉트 없이 바로 런처).
cp "$ROOT/www/launcher.html" "$ROOT/www/index.html"
mkdir -p "$ROOT/android/app/src/main/assets"
rm -rf "$ROOT/android/app/src/main/assets/public"
cp -r "$ROOT/www" "$ROOT/android/app/src/main/assets/public"
cp "$ROOT/capacitor.config.json" "$ROOT/android/app/src/main/assets/capacitor.config.json"
printf '[]\n' > "$ROOT/android/app/src/main/assets/capacitor.plugins.json"
echo "synced: www -> android/app/src/main/assets/public"
du -sh "$ROOT/android/app/src/main/assets/public"
