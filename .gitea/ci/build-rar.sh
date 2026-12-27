#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds komelia_rar (CBR books) from the sources in the repository, for the APKs and, for the unit tests, for this
# computer. The large native libraries come ready-made; this one is small and belongs to the version that is built.
set -euo pipefail
cd "$(dirname "$0")/../.."
NDK_VERSION=28.0.13004108 # as in cmake/android.Dockerfile
OUT=${1:-build/rar}       # OUT/<abi>/libkomelia_rar.so and OUT/host/libkomelia_rar.so
KIND=${2:-all}            # host: only the one for this computer, which doesn't need the NDK

if ! command -v cmake > /dev/null || ! command -v ninja > /dev/null || ! command -v cc > /dev/null; then
    apt-get update -qq
    apt-get install -y -qq --no-install-recommends cmake ninja-build gcc libc6-dev > /dev/null
fi

build() { # NAME, then what cmake needs for it
    local name=$1
    shift
    cmake -G Ninja -S komelia-infra/rar/native -B "build/rar-work/$name" -DCMAKE_BUILD_TYPE=Release "$@" > /dev/null
    cmake --build "build/rar-work/$name" --target komelia_rar
    mkdir -p "$OUT/$name"
    cp "build/rar-work/$name/libkomelia_rar.so" "$OUT/$name/"
}

build host
if [ "$KIND" = host ]; then
    ls -l "$OUT"/*/
    exit 0
fi

NDK=$ANDROID_HOME/ndk/$NDK_VERSION
if [ ! -d "$NDK" ]; then
    sdkmanager "ndk;$NDK_VERSION" > /dev/null
fi
for abi in arm64-v8a x86_64; do
    build "$abi" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26
    "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$OUT/$abi/libkomelia_rar.so"
done
ls -l "$OUT"/*/
