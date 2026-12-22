# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Changing the driver's code during a run (run.py --core): the run going on in the new core. The launcher that
starts it there is the frame's (frame.py launch)."""
from pathlib import Path

from driver import cases, disk, modules
from driver.home import CORE
from driver.lists import Job
from running.remedies import ToDo
from running.runner import MANIFEST, run, take_fix
from running.told import jobs_of
from running.worker import Worker


def carry_on(a):
    """--carry-on (the launcher gives it, never a person): the run that is going on, in this core from here on. All it
    knows is read back from what it wrote down, in order; then each device goes on with what it has left. A test that
    was cut off in the middle by --core now is done again from its first step: what a device is like halfway through a
    test is anybody's guess. What passed is never done again."""
    out = Path(a.out)
    points = cases.points(out)
    if not points or points[0].get('event') != 'started': raise SystemExit('there is no run to go on with in ' + str(out))
    start = points[0]
    was = start['options']
    options = {'out': str(out), 'absent': start.get('absent', []), 'app': was.get('app') or a.app, 'stay': was.get('stay', a.stay),
               'autopilot': was.get('autopilot', a.autopilot), 'project': was['project'], 'fast': was.get('fast', a.fast),
               'recheck': was.get('recheck', a.recheck or 0), 'only_failed': was.get('only_failed', a.recheck_failed),
               'restart': was.get('restart', a.restart), 'verbose': was.get('verbose', a.verbose), 'install': False, 'cut_off': True,
               'pause_after_stuck': was.get('pause_after_stuck', 0),    # one that began before there was this never did it
               'cli': was.get('cli', []),    # the flags its command line gave: they count over a test's own
               # what is secret was never written down: it comes from the command line it was started with, as before
               'given': {**was.get('given', {}), **a.given}}
    nxt = disk.read_json(out / 'core' / 'next.json', {})
    options['starting'] = {name: (serial, [Job(**{k: t[k] for k in ('file', 'values', 'sideways')}) for t in tests])
                           for name, (serial, tests) in (nxt.get('starting') or {}).items()}
    still_starting = set(options['starting'])    # run() takes them out of options: they are watched for there
    handed = next((p for p in reversed(points) if p.get('event') == 'core'), {})
    known = jobs_of(points)
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    told_fixes = [p for p in points if p.get('event') == 'fixed']
    said = {(p['test'], p['check']) for p in points if 'event' not in p and p.get('result') in ('FAIL', 'STUCK')}
    todo = ToDo(out, {}, options['recheck'], carried=True)

    def workers(shared):
        made = {name: Worker(job['serial'], name, [known[n] for n in has.get(name, []) if n in known], options, shared)
                for name, job in start['jobs'].items() if name not in still_starting}
        for w in made.values(): w.starts = 1    # its log and pictures so far are kept
        for p in points[1:]:
            w = made.get(p.get('device'))
            event = p.get('event')
            if event == 'fixed': take_fix(dict(p), list(made.values()), options, todo, 0)
            # of all devices at once, so before those that name one (22 Dec: they were never come to)
            elif event == 'paused':
                for x in made.values(): x.paused = x.name in p['devices']
            elif event == 'carried on':
                for x in made.values(): x.run_is_in(p['core'])
            elif not w: continue
            elif event == 'ends' and 'whole' not in p: w.at = None    # written by an older driver: counts as not done
            elif event in ('begins', 'ends', 'left'): w.take(dict(p))    # with the core it was in: a trial is read back too
            elif event == 'owes': w.owed = dict(p['tests']); w.told_owed = dict(p['tests'])
            elif event == 'moved': w.serial = w.result['serial'] = p['serial']
            elif event == 'again':
                if w.at: w.ended_in[w.at] = w.ended_in.get(w.at, 0) + 1
                if w.at and w.ended_in[w.at] > 1: w.given_up[w.at] = p['why']
                if p.get('gave_up'): w.hung = 2    # given up: it stays out, as it was
        for w in made.values():
            w.run_is_in(CORE)    # a trial of this core is over: all are in it. Of another one (it could not take over): dropped
            # cut off by the core change: done again from its first step. A test the device was in when its process was
            # ended has no end in what was written down, and comes again by itself
            w.result['tests'] = [t for t in w.result['tests'] if not t['stopped']]
            w.at, w.over = None, True
            jobs = w.left_to_do()
            if w.hung > 1: continue    # given up before
            if not jobs: w.through = True; w.result['finished'] = True; continue
            w.through = False
            if not w.paused: w.over = False
        return list(made.values())

    cut = {name: [test] for name, test in (handed.get('cut') or {}).items()}
    return run(None, options, {'workers': workers, 'fixes': len(told_fixes), 'said': said, 'from': handed.get('from', ''),
                               'kind': handed.get('kind', 'between tests'), 'cut': cut, 'back': a.carry_back,
                               'refusals': sum(p.get('event') == 'core refused' for p in points)})


def changed_since(out):
    """What is another version now than at the end of the last run (its manifest): for a run that goes on from it."""
    m = disk.read_json(Path(out, MANIFEST), {})
    if not isinstance(m, dict) or not m.get('cores'): return []
    said, was = [], m['cores'][-1]['core']
    if CORE and was and was != CORE: said.append(f'the driver code is another one than at the end of the last run: {CORE}, then {was}')
    now = {file.stem: version for file, version in modules.ids.items()}
    then = {}
    for mine in m.get('devices', {}).values(): then.update(mine.get('modules') or {})
    for name in sorted({*now, *then}):
        if now.get(name) != then.get(name):
            said.append(f"the module {name} is another version than at the end of the last run: {now.get(name) or 'gone'}, then {then.get(name) or 'not there'}")
    return said
