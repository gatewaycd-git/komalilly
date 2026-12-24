#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# test-linux.sh: runs tests of the database module in Docker, on Linux, as an ordinary user (not root, who may read
# every file), with the sources as they are now (committed or not). For what Windows can't make: names that differ only
# in case, symbolic links, files that can't be read (AwkwardNamesTest).
#   packaging/test-linux.sh [TEST CLASS...]    default: AwkwardNamesTest; needs Docker
#   TEST_LANG=C packaging/test-linux.sh ...    with another locale than C.UTF-8 (C: no UTF-8 file names)
set -euo pipefail
cd "$(dirname "$0")/.."
fail() { echo "test-linux: $*" >&2; exit 1; }
winpath() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
command -v docker > /dev/null || fail "Docker isn't installed"
docker info > /dev/null 2>&1 || fail "Docker isn't running"
for sub in third_party/ChipTextField third_party/secret-service; do
  [ -n "$(ls -A "$sub" 2>/dev/null)" ] || fail "$sub is empty: run git submodule update --init --recursive"
done
tests=("$@"); [ ${#tests[@]} -gt 0 ] || tests=(AwkwardNamesTest)
filters=""; for t in "${tests[@]}"; do filters="$filters --tests snd.komelia.db.offline.$t"; done

mkdir -p build
work=$(winpath "$(mktemp -d "$PWD/build/linux-test-XXXXXX")")
trap 'rm -rf "$work"' EXIT
docker build -q -t komalilly-pkg-linux -f packaging/docker/linux.Dockerfile packaging/docker > /dev/null
{ git ls-files --cached --others --exclude-standard
  for sub in third_party/ChipTextField third_party/secret-service; do git -C "$sub" ls-files | sed "s#^#$sub/#"; done
} | while IFS= read -r f; do [ -f "$f" ] && printf '%s\n' "$f"; done > "$work/files"
tar --force-local -cf "$work/src.tar" -T "$work/files"

docker volume create komalilly-pkg-gradle > /dev/null
MSYS_NO_PATHCONV=1 docker run --rm -v komalilly-pkg-gradle:/gradle -v "$work":/in:ro -e FILTERS="$filters" -e TEST_LANG="${TEST_LANG:-C.UTF-8}" \
  komalilly-pkg-linux bash -c '
set -euo pipefail
useradd -m tester
mkdir /work && cd /work && tar -xf /in/src.tar
cr=$(printf "\r"); grep -rIl "$cr" . | xargs -r sed -i "s/$cr\$//"
chown -R tester /work; mkdir -p /gradle; chown -R tester /gradle
results=komelia-infra/database/sqlite/build/test-results/jvmTest
su tester -c "LANG=$TEST_LANG LC_ALL=$TEST_LANG GRADLE_USER_HOME=/gradle ./gradlew --no-configuration-cache --no-daemon -q :komelia-infra:database:sqlite:jvmTest $FILTERS" || true
for f in $results/*.xml; do
  grep -o "testsuite name=\"[^\"]*\" tests=\"[0-9]*\" skipped=\"[0-9]*\" failures=\"[0-9]*\" errors=\"[0-9]*\"" "$f"
  grep -E "<testcase name=|<failure message=|Caused by:|at snd\.komelia\.|^series:|left out" "$f" | grep -v "Test.*\$lambda" | cut -c1-400
done
! grep -l "<failure" $results/*.xml > /dev/null'
