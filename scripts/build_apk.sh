#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$PWD"
NDK="$ANDROID_HOME/ndk/$NDK_VERSION"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
BIN="$TC/bin"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
JAR="$ANDROID_HOME/platforms/android-35/android.jar"
MAIN=$(find recharged/build/android -name libmain.so | head -1)
EU=$(find recharged/build/android -name recharged_game_eu.so | head -1)
SDLJAVA=$(find "$ROOT_DIR/recharged" -type d -path '*android-project/app/src/main/java' | head -1)

cp recharged/src/launcher/main.cpp launcher-main.cpp
cp recharged/src/platform/session_log.cpp session-log.cpp

# Kumpulkan sumber modul & startup untuk diagnostik
mkdir -p sumber-modul sumber-startup
grep -rlE "source module is missing|recharged_game_" recharged/src recharged/CMakeLists.txt recharged/cmake | xargs -r cp -t sumber-modul || true
grep -rlE "PrepareGraphicsForGame|poll_events" recharged/src recharged/build/android/prepared/aurora/source/lib 2>/dev/null | xargs -r cp --parents -t sumber-startup || true

"$BIN/llvm-nm" -D --defined-only "$MAIN" | grep -w SDL_main

rm -rf apk
mkdir -p apk/lib/arm64-v8a apk/classes apk/dex
cp -r android/java apk/java
cp android/AndroidManifest.xml apk/AndroidManifest.xml

python3 scripts/generate_stubs.py
"$BIN/aarch64-linux-android26-clang++" -shared -fPIC apk/stubs.cpp -o apk/lib/arm64-v8a/libstubs.so -llog -Wl,-z,global -static-libstdc++
cp "$MAIN" "$EU" "$TC/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" apk/lib/arm64-v8a/
"$BIN/llvm-strip" --strip-unneeded apk/lib/arm64-v8a/*.so

javac -source 11 -target 11 -classpath "$JAR" -d apk/classes $(find "$SDLJAVA" apk/java -name '*.java')
"$BT/d8" --min-api 29 --lib "$JAR" --output apk/dex $(find apk/classes -name '*.class')
# Katalog shader bawaan: tanpa ini shader baru dikompilasi saat bermain (patah-patah).
mkdir -p android/assets/graphics
python3 -B recharged/tools/pipeline_catalog.py \
  --catalog recharged/assets/graphics/pipelines.json \
  --output android/assets/graphics/initial_pipeline_cache.db

if [ -d android/res ]; then
  "$BT/aapt2" compile --dir android/res -o apk/res.zip
  "$BT/aapt2" link -o apk/base.apk --manifest apk/AndroidManifest.xml -I "$JAR" -A android/assets apk/res.zip
else
  "$BT/aapt2" link -o apk/base.apk --manifest apk/AndroidManifest.xml -I "$JAR" -A android/assets
fi
(cd apk && zip -qj base.apk dex/*.dex && zip -qr base.apk lib)
"$BT/zipalign" -f -p 4 apk/base.apk apk/aligned.apk

OUT_APK="${APK_NAME:-MSCharged.apk}"
if [ -n "${KEYSTORE_PATH:-}" ] && [ -f "${KEYSTORE_PATH:-}" ]; then
  echo "Menandatangani APK dengan release keystore..."
  "$BT/apksigner" sign \
    --ks "$KEYSTORE_PATH" \
    --ks-pass "pass:${KEYSTORE_PASSWORD}" \
    --ks-key-alias "${KEY_ALIAS}" \
    --key-pass "pass:${KEY_PASSWORD}" \
    --out "$OUT_APK" apk/aligned.apk
else
  echo "Keystore secret tidak diatur: memakai keystore uji otomatis."
  keytool -genkeypair -keystore apk/key.jks -storepass android -keypass android -alias uji -keyalg RSA -validity 10000 -dname CN=MSCharged
  "$BT/apksigner" sign --ks apk/key.jks --ks-pass pass:android --out "$OUT_APK" apk/aligned.apk
fi
