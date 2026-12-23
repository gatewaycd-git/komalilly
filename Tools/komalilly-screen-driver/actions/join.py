# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Tests given while a run is going on in the same folder join it (one run in a folder)."""
from actions.add import add
from driver import cases

DONE = "done"

NEEDS = ('project',)    # from find-project (parts/association.py)

def do(a):
    if not (a.check or a.look) and cases.running(a.out, cases.points(a.out)):    # one run in a folder: what comes meanwhile joins it
        if a.again: raise SystemExit("a run is going on: --fixed does again what failed in it, --add gives it more")
        if a.tests and add(a, a.tests):
            if a.reports: print("a report of the whole run, when it is over: run.py " + " ".join(f"--report-{kind}" for kind in a.reports))
            return DONE
