#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds every Linux package of the commit checked out, in Docker: .deb, .rpm, AppImage, .tar.gz and Flatpak, with
# SHA256SUMS. Needs bash, git and Docker (Linux, or Windows with Git Bash and Docker Desktop), the submodules
# checked out, and the Linux native libraries built first (README.md, "Building").
# Usage: packaging/build-linux.sh [output folder, default build/packages]
#   NATIVE_LIBS   folder with the native libraries (default komelia-infra/jni/src/jvmMain/resources, where
#                 ./gradlew linux-x86_64_copyJniLibs puts them)
#   NO_FLATPAK=1  leave the Flatpak out (its build needs a privileged container)
set -euo pipefail
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths below as they are

# Git Bash: paths as X:/... (git, Docker and bash all take them; /x/... means nothing to Windows programs)
winpath() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
root=$(winpath "$(cd "$(dirname "$0")/.." && pwd)")
cd "$root"
fail() { echo "build-linux: $*" >&2; exit 1; }
step() { echo "== $(date +%H:%M) $*"; }

command -v docker > /dev/null || fail "Docker isn't installed"
docker info > /dev/null 2>&1 || fail "Docker isn't running"
[ -z "$(git status --porcelain --untracked-files=no)" ] \
  || fail "there are uncommitted changes: the packages would match no commit (commit or stash them first)"
version=$(sed -n 's/^app-version *= *"\(.*\)"/\1/p' gradle/libs.versions.toml | tr -d '\r')
[ -n "$version" ] || fail "no app-version in gradle/libs.versions.toml"
natives=${NATIVE_LIBS:-komelia-infra/jni/src/jvmMain/resources}
[ -f "$natives/libkomelia_vips.so" ] || fail "no native libraries in $natives (README.md, \"Building\", \"Linux\")"
for sub in third_party/ChipTextField third_party/secret-service third_party/libarchive third_party/unarr; do
  [ -n "$(ls -A "$sub" 2>/dev/null)" ] || fail "$sub is empty: run git submodule update --init --recursive"
done

out=$(winpath "$(mkdir -p "${1:-build/packages}" && cd "${1:-build/packages}" && pwd)")
mkdir -p build
work=$(winpath "$(mktemp -d "$root/build/packaging-XXXXXX")")
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/libs" "$work/linux"

step "Build images"
docker build -q -t komalilly-pkg-linux -f packaging/docker/linux.Dockerfile packaging/docker > /dev/null
[ -n "${NO_FLATPAK:-}" ] || docker build -q -t komalilly-pkg-flatpak -f packaging/docker/flatpak.Dockerfile packaging/docker > /dev/null

step "Sources of $(git rev-parse --short=8 HEAD)"
git -c core.autocrlf=false archive -o "$work/src.tar" HEAD
tar --force-local --exclude=.git -cf "$work/third_party.tar" \
  third_party/ChipTextField third_party/secret-service third_party/libarchive third_party/unarr
cp "$natives"/lib*.so "$work/libs/"
if [ ! -f "$work/libs/libstdc++.so" ]; then
  # the C++ library the native libraries were built with (GCC 14), for systems with an older one
  docker run --rm gcc:14-bookworm cat /usr/local/lib64/libstdc++.so.6 > "$work/libs/libstdc++.so"
fi

step "App, CBR library, EPUB readers, .deb, .rpm, AppImage, .tar.gz"
docker volume create komalilly-pkg-gradle > /dev/null
# what the containers write belongs to you, not to root (on Linux; on Windows it makes no difference)
owner="$(id -u):$(id -g)"
docker run --rm -v komalilly-pkg-gradle:/gradle -v "$work":/in:ro -v "$work/linux":/out \
  -e GRADLE_USER_HOME=/gradle -e OWNER="$owner" komalilly-pkg-linux bash -c '
set -euo pipefail
tar -xf /in/src.tar; tar -xf /in/third_party.tar
res=komelia-infra/jni/src/jvmMain/resources; mkdir -p $res; cp /in/libs/lib*.so $res/
cmake -G Ninja -S komelia-infra/rar/native -B /tmp/rar -DCMAKE_BUILD_TYPE=Release > /dev/null
cmake --build /tmp/rar --target komelia_rar > /dev/null; cp /tmp/rar/libkomelia_rar.so $res/
./gradlew --no-configuration-cache --no-daemon buildEpubReaders
bash packaging/linux/package.sh /out
chown -R "$OWNER" /out'
mv "$work/linux/komalilly_${version}_amd64.deb" "$work/linux/komalilly-$version-1.x86_64.rpm" \
  "$work/linux/Komalilly-$version-x86_64.AppImage" "$work/linux/Komalilly-$version-linux-x86_64.tar.gz" "$out/"

if [ -z "${NO_FLATPAK:-}" ]; then
  step "Flatpak"
  # flatpak-builder makes its own sandboxes: the container needs these rights
  docker volume create komalilly-pkg-flatpak > /dev/null
  docker run --rm --cap-add SYS_ADMIN --cap-add NET_ADMIN --security-opt seccomp=unconfined \
    --security-opt apparmor=unconfined --security-opt systempaths=unconfined -u 0 \
    -v komalilly-pkg-flatpak:/vol -v "$work/linux/flatpak":/pkg:ro -v "$out":/out -e V="$version" -e OWNER="$owner" \
    komalilly-pkg-flatpak bash -c '
set -euo pipefail
export HOME=/vol; rm -rf /vol/src; mkdir -p /vol/src; cp -r /pkg/. /vol/src/; cd /vol/src
flatpak remote-add --user --if-not-exists flathub https://dl.flathub.org/repo/flathub.flatpakrepo
flatpak-builder --user --install-deps-from=flathub --disable-rofiles-fuse --force-clean --repo=/vol/repo /vol/build \
  app.komalilly.Komalilly.yml
flatpak build-bundle /vol/repo /out/Komalilly-$V-x86_64.flatpak app.komalilly.Komalilly \
  --runtime-repo=https://dl.flathub.org/repo/flathub.flatpakrepo
chown "$OWNER" /out/Komalilly-$V-x86_64.flatpak'
fi

cd "$out"
shopt -s nullglob
sha256sum ./*.deb ./*.rpm ./*.AppImage ./*.tar.gz ./*.flatpak | sed 's|\( \*\{0,1\}\)\./|\1|' > SHA256SUMS-linux
cat SHA256SUMS-linux
echo "build-linux: done, in $out"
