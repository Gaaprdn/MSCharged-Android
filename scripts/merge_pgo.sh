#!/usr/bin/env bash
set -euo pipefail

# Gabungkan file profil .profraw dari HP (folder ./logs/) menjadi satu .profdata.
# Pemakaian:
#   bash scripts/merge_pgo.sh <folder_atau_file_profraw...>
# Output: pgo/default.profdata

if [ "$#" -lt 1 ]; then
  echo "Pemakaian: $0 <folder_atau_file_profraw...>" >&2
  exit 1
fi

NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/${NDK_VERSION:-30.0.16248370}}"
PROFDATA_BIN=""
if [ -x "$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-profdata" ]; then
  PROFDATA_BIN="$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-profdata"
elif command -v llvm-profdata >/dev/null 2>&1; then
  PROFDATA_BIN="$(command -v llvm-profdata)"
else
  echo "llvm-profdata tidak ditemukan. Set ANDROID_NDK_HOME atau install llvm-profdata." >&2
  exit 1
fi

RAW_FILES=()
for arg in "$@"; do
  if [ -d "$arg" ]; then
    while IFS= read -r -d '' f; do
      RAW_FILES+=("$f")
    done < <(find "$arg" -type f -name '*.profraw' -print0)
  elif [ -f "$arg" ]; then
    RAW_FILES+=("$arg")
  fi
done

if [ "${#RAW_FILES[@]}" -eq 0 ]; then
  echo "Tidak ada file .profraw yang ditemukan." >&2
  exit 1
fi

mkdir -p pgo
echo "Menggabungkan ${#RAW_FILES[@]} file .profraw menggunakan $PROFDATA_BIN ..."
"$PROFDATA_BIN" merge -sparse -output=pgo/default.profdata "${RAW_FILES[@]}"
echo "Selesai: pgo/default.profdata"
