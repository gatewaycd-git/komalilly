# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What commands tell a run that is going on (out/fixed.jsonl), and what the run keeps for its devices to read
(out/later.json): the format both sides share."""
import time
from pathlib import Path

import frame
from driver import cases, disk, project
from driver.lists import Job
from driver.valid import load, mistakes


SPEAKS = {'told': 1}    # frame.py: the lines below are in format told 1. Another version: count it up here
LATER = 'later.json'    # in out: tests put off, see put_off()


FIXES = 'fixed.jsonl'    # in out: what --fixed told a run that is going on


def put_off(out):
    """The tests that failed on two devices and have no fix: the others do them last, and what may pass first."""
    return disk.read_json(Path(out, LATER), [])    # none yet: their turn is only a little sooner


def fixes_in(out):
    """What --fixed told the run. A line that is only half there yet is left for the next look."""
    return disk.json_lines(Path(out, FIXES))


def instruction(**more):
    """A line for the run, whole: what isn't given means nothing."""
    return {'format': SPEAKS['told'], 'tests': [], 'install': False, 'recheck': None, 'only_failed': False, 'add': [], 'next': False, 'devices': [], 'anew': {}, **more}


def tell_run(a, what, jobs, more):
    """Leaves a message for the run that is going on, once the tests in it are in order."""
    points = cases.points(a.out)
    load.cache_clear()
    its = project.Project(points[0]['options']['project'])
    wrong = [*its.mistakes()]
    for job in jobs: wrong += mistakes(job.file, its, {*points[0]['options']['given'], *a.given, *job.values})
    if wrong: raise SystemExit('the run was told nothing:\n' + '\n'.join(dict.fromkeys(wrong)))
    theirs = points[0].get('speaks') or {}    # a run started before 21 Dec says nothing: it reads format 1
    if theirs.get('told', frame.FIRST) != SPEAKS['told']:
        raise SystemExit(f"the run was told nothing: it reads instructions in format {theirs.get('told', frame.FIRST)}, this driver writes "
                         f"{SPEAKS['told']}. It goes on as it is; once it ends (or with --pause and --again), the next run takes the driver as it is")
    # several of these can be given at the same moment: each line goes in whole, one after the other
    disk.append_json(Path(a.out, FIXES), instruction(**{'install': a.install, 'recheck': a.recheck, 'only_failed': a.recheck_failed, **more}))
    if not taken(a.out): return False
    answer = [p for p in cases.points(a.out) if p.get('event') in ('fixed', 'not taken')][-1:]
    if answer and answer[0]['event'] == 'not taken': raise SystemExit(f"the run did not take it: {answer[0]['why']}")
    if jobs: print(f'{what}: ' + ', '.join(job.name for job in jobs))
    waits = cases.paused(points)
    if jobs and waits: print(f"paused, so not before --resume: {', '.join(waits)}")
    return True


def taken(out):
    """Whether the run took what was told last. It may end in just that moment, or have been cut off a moment ago."""
    told = len(fixes_in(out))
    while True:
        points = cases.points(out) or []
        if sum(p.get('event') in ('fixed', 'not taken') for p in points) >= told: return True
        if not cases.running(out, points): return False
        time.sleep(.5)


def jobs_of(points):
    """All tests of a run, {name: Job}."""
    told = [t for its in points[0]['jobs'].values() for t in its['tests']] + [t for p in points if p.get('event') == 'fixed' for t in p.get('add', [])]
    return {job.name: job for job in (Job(**{k: t[k] for k in ('file', 'values', 'sideways')}) for t in told)}
