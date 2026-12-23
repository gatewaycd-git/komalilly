# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""--update goes with --sanity and -d."""

NEEDS = ('project',)    # from find-project (parts/association.py)

def do(a):
    if not (a.sanity and (a.device or a.exclude)): raise SystemExit("--update goes with --sanity and -d: the map is made from what is on a device")
