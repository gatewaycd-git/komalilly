# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --wait."""
from driver import cases


def do(a):
    raise SystemExit(cases.wait(a.out))
