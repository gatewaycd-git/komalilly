#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds komelia_rar.dll (CBR books on Windows) from this checkout, with MinGW in Komelia's Windows build image, and
# puts it where the .msi takes it from. Needs bash, Docker and the image (README.md, "Building", "Windows"):
#   docker build -t komelia-build-windows-x86_64 . -f ./cmake/windows-x86_64.Dockerfile
# The checkout is mounted read-only; cmake builds in the container.
set -euo pipefail
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths below as they are
# Git Bash: paths as X:/... (Docker takes them; /x/... means nothing to Windows programs)
winpath() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
root=$(winpath "$(cd "$(dirname "$0")/.." && pwd)")
dest="$root/komelia-app/desktopApp/desktopUnpackedResources/windows"
[ -n "$(ls -A "$root/third_party/libarchive" 2>/dev/null)" ] \
  || { echo "third_party/libarchive is empty: run git submodule update --init --recursive" >&2; exit 1; }
mkdir -p "$dest"
docker run --rm -u 0 --entrypoint bash -v "$root":/src:ro -v "$dest":/out komelia-build-windows-x86_64 -c '
set -euo pipefail
cmake -G Ninja -S /src/komelia-infra/rar/native -B /tmp/b -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE=/src/cmake/windows-x64-toolchain-mingw-x86_64.cmake \
  -DJAVA_INCLUDE_PATH=/jdk/include -DJAVA_INCLUDE_PATH2=/jdk/include/win32 -DJAVA_JVM_LIBRARY=/jdk/lib/jvm.lib > /dev/null
cmake --build /tmp/b --target komelia_rar > /dev/null
cp /tmp/b/komelia_rar.dll /out/'
ls -la "$dest/komelia_rar.dll"
