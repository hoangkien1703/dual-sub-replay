#!/usr/bin/env bash
# Reproducibly compiles Mozilla's Bergamot/Marian translation library for Android
# (arm64-v8a for release/Play and x86_64 for debug emulator tests) with 16 KB ELF
# page alignment and stripped unneeded symbols.
#
# Usage:
#   bash tools/build_bergamot.sh [WORK_DIR]
#
# Prerequisites:
#   - ANDROID_HOME with ndk;28.2.13676358 and cmake;3.22.1 installed
#     (NDK r29's Clang rejects SentencePiece code in the pinned upstream sources).
#   - git and ninja on PATH (or Ninja from Android SDK cmake;3.22.1).
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK_DIR="${1:-${TMPDIR:-/tmp}/dualsub-bergamot-build}"
ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
NDK_VERSION="28.2.13676358"
CMAKE_VERSION="3.22.1"
MOZILLA_TRANSLATIONS_SHA="69455acaecbe8650cdba988dbcf7c10ca20e7c48"
PCRE2_SHA="6ae58beca071f13ccfed31d03b3f479ab520639b"

NDK_DIR="${ANDROID_HOME}/ndk/${NDK_VERSION}"
CMAKE_BIN="${ANDROID_HOME}/cmake/${CMAKE_VERSION}/bin/cmake"
NINJA_BIN="${ANDROID_HOME}/cmake/${CMAKE_VERSION}/bin/ninja"
[[ -x "$CMAKE_BIN" ]] || CMAKE_BIN="$(command -v cmake)"
[[ -x "$NINJA_BIN" ]] || NINJA_BIN="$(command -v ninja)"
TOOLCHAIN_BIN="${NDK_DIR}/toolchains/llvm/prebuilt/linux-x86_64/bin"
STRIP_BIN="${TOOLCHAIN_BIN}/llvm-strip"
READELF_BIN="${TOOLCHAIN_BIN}/llvm-readelf"

if [[ ! -d "$NDK_DIR" ]]; then
  echo "Missing Android NDK ${NDK_VERSION} at ${NDK_DIR}" >&2
  exit 1
fi

mkdir -p "$WORK_DIR"
TRANSLATIONS_DIR="${WORK_DIR}/translations"
PCRE2_DIR="${WORK_DIR}/pcre2"

if [[ ! -d "$TRANSLATIONS_DIR/.git" ]]; then
  git init -q "$TRANSLATIONS_DIR"
  git -C "$TRANSLATIONS_DIR" remote add origin https://github.com/mozilla/translations.git
  git -C "$TRANSLATIONS_DIR" fetch -q --depth=1 origin "$MOZILLA_TRANSLATIONS_SHA"
  git -C "$TRANSLATIONS_DIR" checkout -q FETCH_HEAD
  git -C "$TRANSLATIONS_DIR" submodule update --init --recursive --depth=1 inference/marian-fork inference/3rd_party
fi

if [[ ! -d "$PCRE2_DIR/.git" ]]; then
  git init -q "$PCRE2_DIR"
  git -C "$PCRE2_DIR" remote add origin https://github.com/PCRE2Project/pcre2.git
  git -C "$PCRE2_DIR" fetch -q --depth=1 origin "$PCRE2_SHA"
  git -C "$PCRE2_DIR" checkout -q FETCH_HEAD
fi

build_abi() {
  local abi="$1"
  local out_dir="$2"
  local build_dir="${WORK_DIR}/build-${abi}"
  mkdir -p "$build_dir" "$out_dir"
  echo "=== Configuring ${abi} ==="
  "$CMAKE_BIN" -S "${REPO_ROOT}/app/src/main/cpp" -B "$build_dir" -G Ninja \
    -DCMAKE_MAKE_PROGRAM="$NINJA_BIN" \
    -DCMAKE_TOOLCHAIN_FILE="${NDK_DIR}/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$abi" \
    -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release \
    -DBERGAMOT_TRANSLATIONS_DIR="$TRANSLATIONS_DIR" \
    -DBERGAMOT_PCRE2_DIR="$PCRE2_DIR"
  echo "=== Building ${abi} ==="
  "$CMAKE_BIN" --build "$build_dir" --target dualsub_bergamot --parallel "$(nproc)"
  cp "${build_dir}/libdualsub_bergamot.so" "${out_dir}/libdualsub_bergamot.so"
  "$STRIP_BIN" --strip-unneeded "${out_dir}/libdualsub_bergamot.so"
  echo "=== Verified ${abi} ==="
  ls -lh "${out_dir}/libdualsub_bergamot.so"
  gzip -c "${out_dir}/libdualsub_bergamot.so" | wc -c | awk '{printf "  gzipped: %.2f MB\n", $1/1048576}'
  sha256sum "${out_dir}/libdualsub_bergamot.so"
  "$READELF_BIN" -l "${out_dir}/libdualsub_bergamot.so" | grep "LOAD"
}

build_abi "arm64-v8a" "${REPO_ROOT}/app/src/github/jniLibs/arm64-v8a"
build_abi "x86_64" "${REPO_ROOT}/app/src/debug/jniLibs/x86_64"
