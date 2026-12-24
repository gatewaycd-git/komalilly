#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# test-small-disk.sh: runs the tests that need a disk to fill up (DiskFullTest) in Docker, on a RAM disk of 16 MB,
# with the sources as they are now (committed or not). Nothing on this computer's own disks is filled.
#   packaging/test-small-disk.sh            needs Docker; the first run fetches Gradle's downloads (a few minutes)
set -euo pipefail
cd "$(dirname "$0")/.."
fail() { echo "test-small-disk: $*" >&2; exit 1; }
winpath() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
command -v docker > /dev/null || fail "Docker isn't installed"
docker info > /dev/null 2>&1 || fail "Docker isn't running"
for sub in third_party/ChipTextField third_party/secret-service; do
  [ -n "$(ls -A "$sub" 2>/dev/null)" ] || fail "$sub is empty: run git submodule update --init --recursive"
done

mkdir -p build
work=$(winpath "$(mktemp -d "$PWD/build/small-disk-XXXXXX")")
trap 'rm -rf "$work"' EXIT
docker build -q -t komalilly-pkg-linux -f packaging/docker/linux.Dockerfile packaging/docker > /dev/null
# the sources as they are, without what git ignores (builds, the developer's own files)
{ git ls-files --cached --others --exclude-standard
  for sub in third_party/ChipTextField third_party/secret-service; do git -C "$sub" ls-files | sed "s#^#$sub/#"; done
} | while IFS= read -r f; do [ -f "$f" ] && printf '%s\n' "$f"; done > "$work/files"
tar --force-local -cf "$work/src.tar" -T "$work/files"

docker volume create komalilly-pkg-gradle > /dev/null
MSYS_NO_PATHCONV=1 docker run --rm --tmpfs /small:size=16m,mode=1777 -v komalilly-pkg-gradle:/gradle -v "$work":/in:ro \
  -e GRADLE_USER_HOME=/gradle -e SMALL_DISK=/small komalilly-pkg-linux bash -c '
set -euo pipefail
mkdir /work && cd /work && tar -xf /in/src.tar
# a Windows checkout has Windows line endings, which Gradle and the shell scripts take as part of the text
cr=$(printf "\r"); grep -rIl "$cr" . | xargs -r sed -i "s/$cr\$//"
./gradlew --no-configuration-cache --no-daemon -q :komelia-infra:database:sqlite:jvmTest \
  --tests "snd.komelia.db.offline.DiskFullTest" || {
    # each test, and for a failed one its message, the causes and the lines of our own code it went through
    cat komelia-infra/database/sqlite/build/test-results/jvmTest/*.xml \
      | grep -E "<testcase name=|<failure message=|Caused by:|at snd\.komelia\." | grep -v "at snd.komelia.*Test.*\$lambda" | cut -c1-300
    exit 1; }
grep -o "tests=\"[0-9]*\" skipped=\"[0-9]*\" failures=\"[0-9]*\" errors=\"[0-9]*\"" \
  komelia-infra/database/sqlite/build/test-results/jvmTest/TEST-snd.komelia.db.offline.DiskFullTest.xml'
