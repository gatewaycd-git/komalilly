# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What to run where: the devices meant, the tests on each, and what the last run left to do."""
import json
import re
import tempfile
import time
from dataclasses import replace
from pathlib import Path

from driver import cases, health, inventory, project
from driver.lists import Job, Lists
from driver.valid import mistakes
from driver.home import outside
from running.handover import changed_since


def excluded(names, folder):
    """The serials --exclude-devices means, of names, groups and serials. A name nobody knows stops everything: with a
    slip of the pen the device would be used after all."""
    here, devices = health.connected(), inventory.Devices(folder)
    out = set()
    for d in names or []:
        if d in devices.part('groups'): serials = [s for name in devices.inside(d) for s in devices.serials(name)]
        elif d in devices.part('devices'): serials = devices.serials(d)
        elif d in here: serials = [d]
        else: raise SystemExit(f'--exclude-devices: there is no {d}; there are ' + ', '.join(dict.fromkeys([*devices.part('groups'), *devices.part('devices'), *map(devices.name, here)])))
        out.update(serials)
    return out


def absent(asked, folder, without=()):
    """The devices meant by a group or by "all" that aren't connected. They don't stop the others, but a run that passed
    without them must say so."""
    here, devices = health.connected(), inventory.Devices(folder)
    known = devices.part('devices')
    names = [name for d in asked or [] for name in (known if d == 'all' else devices.inside(d) or ([d] if d in known else []))]
    return [name for name in dict.fromkeys(names) if not devices.is_here(name, [*here, *without])]


def chosen(asked, folder, without=()):
    """The devices to use, as {name: serial}: by the names and groups in devices.yaml, or by serial. without: serials
    that are left alone, however they were asked for."""
    here, devices = health.connected(), inventory.Devices(folder)
    if not here: raise SystemExit('no device is connected: "adb devices" lists none')
    there = {devices.name(serial): serial for serial in here}
    if not asked:
        if len(here) > 1 and not without: raise SystemExit('several devices are connected; say which with -d, or -d all: ' + ', '.join(there))
        asked = ['all']
    if 'all' in asked: asked = list(there)
    found = {}
    for d in asked:
        if d in devices.part('groups'): found.update({name: there[name] for name in devices.inside(d) if name in there}); continue
        serial, _, name = d.partition('=')
        if serial in devices.part('devices') and not devices.is_here(serial, here): continue
        serial = there.get(serial, serial)
        if serial not in here: raise SystemExit(f'{d} is not connected; connected: ' + ', '.join(there))
        found[name or devices.name(serial)] = serial
    found = {name: serial for name, serial in found.items() if serial not in without}
    if not found and without: raise SystemExit('no device is left: --exclude-devices leaves out all that were asked for')
    if not found: raise SystemExit(f"nothing of {', '.join(asked)} is connected; connected: " + ', '.join(there))
    return {re.sub(r'\W+', '-', name): serial for name, serial in found.items()}


def last_run(a):
    """What came of each test the last time, {(device, test): result}. When that run was cut off, from what it had
    told until then. The devices and options are taken over too, unless others were given."""
    points = cases.points(a.out)
    if points is None: raise SystemExit(f'there are no results yet to go on from ({a.out})')
    if not points or 'jobs' not in points[0]: raise SystemExit('the last run did not get far enough to go on from')
    jobs = points[0]['jobs']
    a.device = a.device or [f"{job['serial']}={name}" for name, job in jobs.items()]
    was = points[0]['options']
    a.given = {**was.pop('given', {}), **a.given}
    # the run keeps some options under other names than the command line's (only_failed is --recheck-failed);
    # one it doesn't know at all is left out and said, rather than stopping --again
    named = {'only_failed': 'recheck_failed'}
    for k, v in was.items():
        if not hasattr(a, named.get(k, k)): print(f'the last run had an option this driver does not know ({k}): left out', flush=True); continue
        mine = named.get(k, k)
        if mine in getattr(a, 'cli', ()) and k != 'cli': continue    # said on this command line: that counts, a 0 too
        setattr(a, mine, v if k == 'pause_after_stuck' else getattr(a, mine) or v)
    results = Path(a.out, 'results.json')
    if points[-1].get('event') == 'done' and results.exists():
        before = {(d['device'], t['name']): t for d in json.loads(results.read_text(encoding='utf8'))['devices'] for t in d['tests']}
    else:
        print('the last run was cut off: this goes on from there')
        a.cut_off = True
        before = {at: {'passed': True} for at in cases.through(points)}
    for name, job in jobs.items():
        for t in (t for fix in points if fix.get('event') == 'fixed' for t in fix.get('add', [])):
            if name in t.get('devices', [name]): job['tests'].append({k: t[k] for k in ('file', 'values', 'sideways')})
    # what was taken out again, or left out, doesn't come back
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    for name, job in jobs.items(): job['tests'] = [t for t in job['tests'] if Job(**t).name in has.get(name, [Job(**t).name])]
    # those a device never came to have no result
    for name, job in jobs.items():
        for told in job['tests']: before.setdefault((name, Job(**told).name), {'passed': False, 'step': 1, 'kept': {}})
    a.last = {name: [Job(**told) for told in job['tests']] for name, job in jobs.items()}
    return before


def plan(a):
    """What to run where: ([(serial, device, [(test, first step, kept)])], the options). None when there is nothing to do."""
    a.cut_off = False
    before = {}    # (device, test) -> its last result
    if a.again or a.first != '1': before = last_run(a)
    its = project.Project(a.project)
    if a.again:
        for said in changed_since(a.out): print(said, flush=True)
    lists = Lists(its.folder).add(a.tests)
    configs = Lists(its.folder).configs(getattr(a, 'configs', None) or [])    # --with
    lists.wrong += configs.wrong
    # the flags of the configs: those named as tests, then those of --with over them; the command line over all
    for said in outside('gather_flags').apply(a, lists.sources + configs.sources): print(said, flush=True)
    a.device = a.device or configs.devices or lists.devices
    for job in lists.jobs: job.sideways = job.sideways or a.sideways
    asked = lists.jobs or (list({job.name: job for jobs in a.last.values() for job in jobs}.values()) if a.again else [])
    lists.jobs = asked
    wrong = [*its.mistakes(), *lists.wrong] + [f'{its.folder / "app.py"}: it is out of order: {its.out_of_order}'] * bool(a.check and its.out_of_order)
    bad = {job.name: found for job in asked if (found := mistakes(job.file, its, {*a.given, *job.values}))}
    if wrong or a.check and bad or bad and len(bad) == len(asked):
        raise SystemExit('nothing was run:\n' + '\n'.join(dict.fromkeys([*wrong, *(x for found in bad.values() for x in found)])))
    if its.out_of_order: print(f'app.py is out of order, and what needs something of it fails: {its.out_of_order}', flush=True)
    for name, found in bad.items(): print(f'{name} is not in order, the others are run: ' + '; '.join(found), flush=True)
    if a.look:
        devices = chosen(a.device, its.folder, excluded(a.exclude, its.folder))
        refuse_busy(a.out, devices)
        for name, serial in devices.items(): print(f'\n{name}:'); look(its, serial)
        return None
    if not asked:
        there = {kind: ', '.join(sorted(p.stem for p in (its.folder / kind).glob('*.yaml'))) for kind in ('tests', 'lists')}
        raise SystemExit(f"say which tests to run, or all\ntests: {there['tests'] or 'none'}\nlists: {there['lists'] or 'none'}")
    if a.check: print(f'{its.said.get("name") or its.folder.name}: {len(asked)} tests are in order'); return None
    asked.sort(key=Job.alone)    # those that wait for each other: last

    def on(device, job):
        was = before.get((device, job.name), {})
        first = int(was.get('step') or 1) if a.first == 'failed' else int(a.first)
        if a.first == 'failed' and was.get('marks'): return replace(job, so_far=was)    # what it still owes, wherever that is in it
        # a secret that a step before that one kept is written nowhere (driver/private.py): from the first step, then
        if a.first == 'failed' and was.get('not_kept'): first = 1
        return replace(job, first=first, kept=was.get('kept', {}) if first > 1 else {})

    def to_do(device, serial):
        """With --again what didn't pass; with --install too, first that and then the rest: it passed with another app."""
        passed = lambda job: bool(before[device, job.name].get('passed'))
        may = [job for job in asked if not devices.why_not(serial, job.file, its)]
        if not a.again: return [on(device, job) for job in may]
        there = [job for job in may if (device, job.name) in before]
        return [on(device, job) for job in (sorted(there, key=passed) if a.install else [job for job in there if not passed(job)])]

    without = excluded(a.exclude, its.folder)
    devices = inventory.Devices(its.folder)
    starting = {}    # name: serial, of those started now
    for name in absent(a.device, its.folder, without):
        if not (command := devices.starter(name)) or not devices.serials(name): continue
        serial = devices.serials(name)[0]
        if not to_do(name, serial): continue    # nothing to do there: left as it is
        if why := health.launch(command): print(f'{name} is not running and could not be started: {why}', flush=True); continue
        starting[name] = serial
        print(f'{name} is not running: it is started, and joins the run once it is up', flush=True)
    try: use = chosen(a.device, its.folder, without)
    except SystemExit:
        if not starting: raise
        print(f"none of the devices is there yet: waiting for {', '.join(starting)} to come up (6 minutes at most)", flush=True)
        end_at = time.time() + 360
        while time.time() < end_at and not any(health.comes_up(serial, 4) for serial in starting.values()): pass
        try: use = chosen(a.device, its.folder, without)
        except SystemExit: raise SystemExit(f"nothing was run: {', '.join(starting)} did not come up in 6 minutes; look at their windows") from None
    starting = {name: serial for name, serial in starting.items() if serial not in use.values()}
    missing = absent(a.device, its.folder, without)
    if gone := [d for d in missing if d not in starting]: print(f"not connected, so not tested: {', '.join(gone)}", flush=True)

    left_out = {name: {job.name: why for job in asked if (why := devices.why_not(serial, job.file, its))} for name, serial in use.items()}
    for name, tests in left_out.items():    # said, or somebody looks for them in the results
        for why in dict.fromkeys(tests.values()): print(f"{name} leaves out {', '.join(t for t, w in tests.items() if w == why)}: {why}")
    jobs = [(serial, name, to_do(name, serial)) for name, serial in use.items()]
    jobs = [j for j in jobs if j[2]]
    later = {name: (serial, to_do(name, serial)) for name, serial in starting.items()}
    if not jobs and not later: print('everything passed the last time' if a.again else 'none of these can run on these devices: see devices.yaml, or run.py --setup'); return None
    return jobs, {'out': a.out, 'absent': missing, 'starting': later, 'app': a.app, 'fast': a.fast, 'stay': a.stay, 'given': a.given, 'autopilot': a.autopilot,
                  'install': a.install, 'recheck': a.recheck or 0, 'only_failed': a.recheck_failed, 'restart': a.restart, 'cut_off': a.cut_off, 'pause_after_stuck': a.pause_after_stuck, 'verbose': a.verbose, 'project': str(a.project),
                  'cli': list(getattr(a, 'cli', []))}


def refuse_busy(out, devices):
    """Looking wakes a device and closes its notification shade, which a test on it didn't ask for."""
    told = cases.points(out)
    if not cases.running(out, told): return
    if busy := [name for name in cases.at_work(told) if name in devices or told[0]['jobs'].get(name, {}).get('serial') in devices.values()]:
        raise SystemExit(f"nothing was looked at: {', '.join(busy)} is in the middle of a run's tests. --pause -d {' '.join(busy)} lets it end the test "
                         'it is in and then wait (--resume goes on), or name a free device with -d')


def look(its, serial):
    """Prints what is on the screen, as a test can name it."""
    with tempfile.TemporaryDirectory() as out:
        device = its.app(serial, its.app_id(), out, None, its)
        s = device.still()
        print(f'{s.pkg}, {s.W} x {s.H}; the driver takes it for: {device.where()}')
        for n in s.nodes:
            if n.label: print(f"  {n.label!r}" + ('  (a field)' if n.cls == 'EditText' else '  (can be tapped)' if n.target() and n.target().on('clickable') else ''))
