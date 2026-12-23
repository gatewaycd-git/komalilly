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
    # one that left comes back with any fix, also when it went before a test had a result (23 Dec: an emulator that was gone)
    left = gone(points)
    if a.device not in (None, ['all']): left = [d for d in left if d in a.device]
    if not chosen_ones and left:
        if tell_run(a, f'{", ".join(left)}: back in the run, with the tests it has left', [], {'tests': []}): return
        raise SystemExit('the run ended just then: --again does what did not pass')
    if not chosen_ones: raise SystemExit('none of these has failed so far; failed: ' + (', '.join(sorted(failed)) or 'nothing'))
    if not tell_run(a, 'each device does again, after the test it is in', [jobs[n] for n in chosen_ones], {'tests': chosen_ones}):
        raise SystemExit('the run ended just then: --again does what did not pass')


def gone(points):
    """The devices that left the run in trouble and haven't begun anything since."""
    last = {p['device']: p for p in points if p.get('event') in ('left', 'begins')}
    return sorted(d for d, p in last.items() if p['event'] == 'left' and p.get('why'))


def do(a): fixed(a)
