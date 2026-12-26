# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --fixed: tells the run that is going on that what failed has a fix, or that a test is to be done once more."""
from pathlib import Path

from actions.swap import devices_of
from driver import cases
from running.told import jobs_of, tell_run

ENDED = 'the run ended just then: --again does what did not pass'


def fixed(a):
    """Tells the run that is going on that what failed has a fix: in a test, the project, or the app (--install). With -d
    only for those devices. A test named that failed nowhere there is done once more all the same: somebody changed it, or
    wants to see it again; one that is still to come is only read afresh."""
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on: --again does what did not pass')
    every, on = devices_of(points, a.device)
    jobs = jobs_of(points)
    wanted = named(a.fixed, jobs)
    how = {(d, test): result for (d, test), result in results(points).items() if d in (on or every)}
    failed = sorted({test for (_, test), result in how.items() if result not in ('passed', 'in it')})
    tests = [test for test in failed if test in wanted or not a.fixed]
    left = [d for d in gone(points) if d in (on or every)]
    if not a.fixed and not tests:
        # one that left comes back with any fix, also when it went before a test had a result (23 Dec: an emulator that was gone)
        if left:
            if tell_run(a, '', [], {'tests': [], 'devices': on}): print(f'{", ".join(left)}: back in the run, with the tests it has left'); return
            raise SystemExit(ENDED)
        raise SystemExit('none of these has failed so far; failed: nothing')

    others = [test for test in wanted if test not in tests]    # they failed on none of these devices
    anew = {d: [test for test in others if (d, test) in how] for d in on or every}
    anew = {d: its for d, its in anew.items() if its}
    waits = [test for test in others if not any(test in its for its in anew.values())]
    more = {'tests': [*tests, *waits], 'devices': on, 'anew': anew}
    if not tell_run(a, '', [jobs[n] for n in dict.fromkeys([*tests, *others])], more): raise SystemExit(ENDED)
    who = ', '.join(on) or 'each device'
    if tests: print(f'{who} does again, after the test it is in: ' + ', '.join(tests))
    for d, its in anew.items(): print(f'{d} does once more, though it had not failed there: ' + ', '.join(its))
    if waits: print(f'still to come on {who}, and done in its turn as it is now: ' + ', '.join(waits))
    if waiting := [d for d in cases.paused(points) if d in (on or every)]: print(f"paused, so not before --resume: {', '.join(waiting)}")


def named(asked, jobs):
    """The tests of the run that were asked for, by their whole name or their file's; one it doesn't have is a mistake."""
    fits = lambda x: [name for name, job in jobs.items() if x == name or x == Path(job.file).stem]
    if unknown := [x for x in asked if not fits(x)]:
        raise SystemExit(f"the run was told nothing: it has no test {', '.join(unknown)}; --add gives it one. Its tests: {', '.join(sorted(jobs))}")
    return list(dict.fromkeys(name for x in asked for name in fits(x)))


def results(points):
    """{(device, test): how it went the last time, or "in it"}; also of one still going on, when something in it went wrong already."""
    last = {}
    for p in points:
        if p.get('event') == 'begins':
            if last.get((p['device'], p['test'])) in (None, 'passed'): last[p['device'], p['test']] = 'in it'    # one that failed has, until it passed
        elif p.get('event') == 'ends' or p.get('result') in ('FAIL', 'STUCK'): last[p['device'], p['test']] = p['result']
    return last


def gone(points):
    """The devices that left the run in trouble and haven't begun anything since."""
    last = {p['device']: p for p in points if p.get('event') in ('left', 'begins')}
    return sorted(d for d, p in last.items() if p['event'] == 'left' and p.get('why'))


def do(a): fixed(a)
