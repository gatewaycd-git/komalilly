#!/bin/bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Records the baseline profile and puts it into the app (komelia-app/androidApp/src/main/baseline-prof.txt).
# Usage: record.sh SERIAL [APP_ID]  (APP_ID: the installed build the device is signed in with; app.komalilly.meadow)
# The device must be signed in to the screen driver's test Komga (127.0.0.1:25601) with its "Pressed Flowers"
# library. Its data stays: both APKs are installed over what is there, nothing is uninstalled. Build them first:
#   ./gradlew :komelia-app:androidApp:assembleBenchmark :komelia-app:baselineprofile:assembleBenchmark \
#       -Psnd.android.variant=fdroid -Psnd.android.abi=x86_64
# The profile is only taken when every part of the walk was reached; otherwise it says which were not.
export MSYS_NO_PATHCONV=1
S=$1; APP=${2:-app.komalilly.meadow}; A=${ADB:-adb}
ROOT=$(cd "$(dirname "$0")/../.." && { pwd -W 2>/dev/null || pwd; })    # -W: a path that Windows' adb.exe can read
B=$ROOT/komelia-app/baselineprofile/build
OUT=/sdcard/Android/media/app.komalilly.baselineprofile
[ -n "$S" ] || { echo "say which device: record.sh SERIAL"; exit 1; }
"$A" -s "$S" get-state >/dev/null 2>&1 || { echo "PROFILE: $S is not connected"; exit 1; }
for apk in "$ROOT/komelia-app/androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk" "$B/outputs/apk/benchmark/baselineprofile-benchmark.apk"; do
  [ -f "$apk" ] || { echo "PROFILE: $apk is not built yet (see the top of this file)"; exit 1; }
  "$A" -s "$S" install -r -t "$apk" | grep -q Success || { echo "PROFILE: $apk could not be installed on $S"; exit 1; }
done
"$A" -s "$S" reverse tcp:25601 tcp:25601 >/dev/null
"$A" -s "$S" shell rm -rf $OUT
"$A" -s "$S" logcat -c
mkdir -p "$B"; echo "recording on $S, $(date +%H:%M) (about 6 minutes)"
"$A" -s "$S" shell am instrument -w -e androidx.benchmark.enabledRules BaselineProfile -e app "$APP" \
  app.komalilly.baselineprofile/androidx.test.runner.AndroidJUnitRunner > "$B/record.log" 2>&1
"$A" -s "$S" logcat -d -s KomalillyProfile:* | grep KomalillyProfile > "$B/parts.log"
grep -q "^OK" "$B/record.log" || { echo "PROFILE: the recording failed:"; tail -15 "$B/record.log"; exit 1; }
missing=$(for p in home browse comic pdf epub; do grep -q "KomalillyProfile: $p: done" "$B/parts.log" || echo $p; done | tr '\n' ' ')
[ -z "$missing" ] || { echo "PROFILE NOT TAKEN: never reached: $missing(see $B/parts.log)"; exit 2; }
F=$("$A" -s "$S" shell "ls $OUT/*-baseline-prof.txt" | tr -d '\r' | grep -v startup | head -1)
"$A" -s "$S" pull "$F" "$B/baseline-prof.txt" >/dev/null || { echo "PROFILE: the file could not be fetched from $S"; exit 1; }
cp "$B/baseline-prof.txt" "$ROOT/komelia-app/androidApp/src/main/baseline-prof.txt"
echo "PROFILE TAKEN: $(wc -l < "$B/baseline-prof.txt") rules in komelia-app/androidApp/src/main/baseline-prof.txt"
