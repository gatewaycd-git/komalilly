# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Says which version a release made now would be: Major.Feature.Patch. Changes nothing.

    python packaging/next-version.py                  the next feature on the roadmap isn't done: Feature stays
    python packaging/next-version.py --feature-done   it is done and works: Feature goes up by one

What counts is every commit since the last release's tag (v1.2.63), merges too, and the commit that sets the version,
which is still to be made. With a new Feature, Patch is that count; without one, the count is added to the last Patch.
Run it with everything for the release committed, and with the tags there (git fetch --tags).
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOGUE = "gradle/libs.versions.toml"


def git(*args):
    done = subprocess.run(["git", *args], cwd=ROOT, capture_output=True, encoding="utf-8")
    if done.returncode:
        sys.exit(f"git {args[0]}: {done.stderr.strip()}")
    return done.stdout


def name(version):
    return ".".join(map(str, version))


if sys.argv[1:] not in ([], ["--feature-done"]):
    sys.exit(__doc__)
feature_done = len(sys.argv) > 1

if git("rev-parse", "--is-shallow-repository").strip() == "true":
    sys.exit("This clone doesn't have all commits, so they can't be counted: git fetch --unshallow --tags")
tags = [re.fullmatch(r"v(\d+)\.(\d+)\.(\d+)", tag) for tag in git("tag", "--merged", "HEAD").split()]
releases = [tuple(map(int, tag.groups())) for tag in tags if tag]
if not releases:
    sys.exit("No release's tag (v1.2.63) leads here: git fetch --tags")
last = max(releases)

major, feature, patch = last
if feature_done:
    feature, patch = feature + 1, 0
commits = int(git("rev-list", "--count", f"v{name(last)}..HEAD"))
if not commits:
    sys.exit(f"Nothing was committed since {name(last)}.")

line = re.search(r'^app-version\s*=\s*"(\d+)\.(\d+)\.(\d+)"', git("show", f"HEAD:{CATALOGUE}"), re.MULTILINE)
committed = tuple(map(int, line.groups())) if line else None
if committed == (major, feature, patch + commits):
    print(f"{name(committed)} is set already, and right for this commit.")
    sys.exit()
if committed != last:
    print(f"Note: {CATALOGUE} says {name(committed) if committed else 'no version'}, but the last release's tag here is "
          f"v{name(last)}. If there was a release since, get its tag first: git fetch --tags", file=sys.stderr)

version = (major, feature, patch + commits + 1)
if version[2] > 999:
    sys.exit(f"{name(version)}: Patch can't go past 999, as Android's version code has three digits for it.")
print(f"{name(version)}   ({commits} commits since {name(last)}, and the one that sets the version)")
print(f"Android's version code: {version[0] * 1_000_000 + version[1] * 1_000 + version[2]}")
