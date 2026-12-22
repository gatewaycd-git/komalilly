# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --fixed: tells the run that is going on that what failed has a fix."""
from pathlib import Path

from driver import cases
from running.told import jobs_of, tell_run


def fixed(a):
    """Tells the run that is going on that what failed has a fix: in a test, the project, or the app (--install)."""
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on: --again does what did not pass')
    last = {}    # also of a test that is still going on, when something in it went wrong already
    for p in points:
        if p.get('event') == 'ends' or p.get('result') in ('FAIL', 'STUCK'): last[p['device'], p['test']] = p['result']
    failed = {test for (_, test), result in last.items() if result != 'passed'}
    jobs = jobs_of(points)
    chosen_ones = sorted(n for n in failed if not a.fixed or n in a.fixed or Path(jobs[n].file).stem in a.fixed)
    if not chosen_ones: raise SystemExit('none of these has failed so far; failed: ' + (', '.join(sorted(failed)) or 'nothing'))
    if not tell_run(a, 'each device does again, after the test it is in', [jobs[n] for n in chosen_ones], {'tests': chosen_ones}):
        raise SystemExit('the run ended just then: --again does what did not pass')


def do(a): fixed(a)
