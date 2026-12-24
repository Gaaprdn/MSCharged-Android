#!/usr/bin/env bash
set -euo pipefail

NDK="$ANDROID_HOME/ndk/$NDK_VERSION"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
SYS="$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android"
MAIN=$(find recharged/build/android -name libmain.so | head -1)
EU=$(find recharged/build/android -name recharged_game_eu.so | head -1)
test -n "$MAIN" && test -n "$EU"

{
  echo "== Titik masuk di libmain.so"
  "$BIN/llvm-nm" -D --defined-only "$MAIN" | grep -E " (main|SDL_main|JNI_OnLoad)$| Java_org_libsdl" | sed -n 1,20p || true
  echo "== JNI AuroraSurface di libmain.so"
  "$BIN/llvm-nm" -D --defined-only "$MAIN" | grep nativeSetSurfaceReady || echo "(TIDAK DITEMUKAN)"
  echo "== Simbol modul PAL yang tidak tersedia"
  "$BIN/llvm-nm" -D --undefined-only "$EU" | awk '$1=="U"{print $2}' | sed 's/@.*//' | sort -u > perlu.txt
  # Sebagian *.so di sysroot hanyalah skrip linker; llvm-nm gagal pada file itu
  # tetapi tetap membaca file lainnya.
  { "$BIN/llvm-nm" -D --defined-only "$MAIN" "$SYS"/33/*.so "$SYS"/libc++_shared.so 2>/dev/null || true; } | awk 'NF==3{print $3}' | sed 's/@.*//' | sort -u > ada.txt
  comm -23 perlu.txt ada.txt | "$BIN/llvm-cxxfilt"
} > cek-simbol.txt

wc -l cek-simbol.txt
