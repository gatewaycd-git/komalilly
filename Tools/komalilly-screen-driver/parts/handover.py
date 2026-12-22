# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Changing the driver's code during a run (run.py --core): the launcher, and the run going on in the new core."""
import os
import subprocess
import sys
import threading
import time
from pathlib import Path

from driver import cases, core, disk, modules
from driver.home import CORE, HOME
from driver.lists import Job
from driver.remedies import ToDo
from parts.runner import MANIFEST, run, take_fix
from parts.told import jobs_of
from parts.worker import Worker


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
            elif not w: continue
            elif event == 'ends' and 'whole' not in p: w.at = None    # written by an older driver: counts as not done
            elif event in ('begins', 'ends', 'left'): w.take(dict(p))
            elif event == 'owes': w.owed = dict(p['tests']); w.told_owed = dict(p['tests'])
            elif event == 'moved': w.serial = w.result['serial'] = p['serial']
            elif event == 'again':
                if w.at: w.ended_in[w.at] = w.ended_in.get(w.at, 0) + 1
                if w.at and w.ended_in[w.at] > 1: w.given_up[w.at] = p['why']
                if p.get('gave_up'): w.hung = 2    # given up: it stays out, as it was
            if event == 'paused':
                for x in made.values(): x.paused = x.name in p['devices']
        for w in made.values():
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


def from_snapshot(a):
    """Starts the run from a snapshot of the driver's code (see core.py), and stays to start it again from another one
    when the run hands over (run.py --core). Gives the run's exit code.

    A new core that can not take the run over (it ends before it says "carried on") gets one more chance in no way:
    the run goes back to the core it had, which says so in points.jsonl ("core failed", then "carried on" with back).
    Only when that fails too does the run stop, as if cut off: --resume goes on with it."""
    try: now = core.snapshot(a.out)
    except core.CoreError as e: raise SystemExit(f'nothing was run: {e}') from None
    core.tidy(a.out, {now})
    argv, back = sys.argv[1:], None    # back: the core to go back to when the one starting now can't take over
    while True:
        env = {**os.environ, 'SCREEN_DRIVER_HOME': str(HOME), 'SCREEN_DRIVER_CORE': now, 'SCREEN_DRIVER_LAUNCHER': str(os.getpid()),
               'SCREEN_DRIVER_BUILT': '1'}    # built already, if it had to be: not once more in there
        told_before = len(cases.points(a.out) or [])
        program = subprocess.Popen([sys.executable, str(core.folder(a.out, now) / 'run.py'), *argv], env=env)
        keep_alive = threading.Event() if back else None
        if keep_alive: threading.Thread(target=still_alive, args=(a.out, keep_alive), daemon=True).start()
        stopped_by_hand = False
        while True:
            try: code = program.wait(); break
            except KeyboardInterrupt: stopped_by_hand = True    # it has the Ctrl+C too, and ends as it does without a snapshot
        if keep_alive: keep_alive.set()
        if back and not took_over(a.out, told_before, now):
            why = f'the new core {now} ended (code {code}) before it took the run over'
            if back == now:
                print(f'{why}, and so did the one before it: the run stops here. --resume goes on with it', flush=True)
                disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': '', 'why': why}, locked=False)
                return 2
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            # the run's own program is gone: the launcher is the only writer now
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now    # a second failure ends it
            continue
        told = cases.points(a.out) or []
        if code != core.HANDOVER and back and back != now and not stopped_by_hand and told and told[-1].get('event') not in ('done', 'core'):
            # a new core that took the run over and broke later in it: once more in the one it had before
            why = f'the new core {now} ended (code {code}) in the middle of the run'
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now
            continue
        if code != core.HANDOVER: return code
        nxt = disk.read_json(Path(a.out, 'core', 'next.json'), {})
        then = nxt.get('core', '')
        if not then or not core.is_whole(core.folder(a.out, then), then):
            print(f'the run was to go on in core {then or "?"}, which is not there whole: it goes on in core {now}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': then, 'back_to': now,
                                                           'why': 'the new core is not there whole'}, locked=False)
            then = now
        back, now, argv = now, then, ['--carry-on', *sys.argv[1:]]


def took_over(out, told_before, now):
    """Whether the core started last said, in what it wrote after told_before lines, that it carried the run on."""
    return any(p.get('event') == 'carried on' and p.get('core') == now for p in (cases.points(out) or [])[told_before:])


def still_alive(out, done):
    """While one core hands over to another, the run still counts as going on: for --fixed, --add, --wait, watch-out."""
    while not done.wait(2):
        try: Path(out, 'alive').touch()
        except OSError: pass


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
