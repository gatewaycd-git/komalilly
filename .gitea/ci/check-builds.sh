#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# The F-Droid APK must hold nothing of Find details (its code, the addresses it asks); the other one must hold all of
# it, which also shows that this check finds what it looks for. Usage: check-builds.sh <full.apk> <fdroid.apk>
set -euo pipefail

marks=(
  "snd/komelia/finder/Finder;"
  "snd/komelia/finder/SourceHttp;"
  "snd/komelia/finder/AniListSource;"
  "snd/komelia/finder/MangaUpdatesSource;"
  "snd/komelia/finder/ComicVineSource;"
  "snd/komelia/finder/BookDetailsSaver;"
  "snd/komelia/ui/settings/finddetails/FindDetailsSheetViewModel;"
  "graphql.anilist.co"
  "api.mangaupdates.com"
  "comicvine.gamespot.com"
)

[ $# -eq 2 ] || { echo "usage: $0 <full.apk> <fdroid.apk>" >&2; exit 2; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for apk in "$1" "$2"; do
  [ -f "$apk" ] || { echo "there is no $apk" >&2; exit 2; }
done
unzip -p "$1" '*.dex' > "$work/full"
unzip -p "$2" '*.dex' > "$work/fdroid"

wrong=0
for mark in "${marks[@]}"; do
  grep -aqF "$mark" "$work/full" || { echo "missing from the full build: $mark"; wrong=1; }
  ! grep -aqF "$mark" "$work/fdroid" || { echo "in the F-Droid build: $mark"; wrong=1; }
done
# anything else of the finder besides the stand-ins and where undo copies are kept
others=$(grep -aoE 'Lsnd/komelia/finder/[A-Za-z0-9_$/]+;' "$work/fdroid" | sort -u \
  | grep -vE 'finder/(FindDetails|FindDetailsKt|FindDetailsCopiesRepository);' || true)
[ -z "$others" ] || { echo "in the F-Droid build:"; echo "$others"; wrong=1; }
[ "$wrong" -eq 0 ] && echo "The F-Droid build has nothing of Find details; the full build has all of it."
exit "$wrong"
