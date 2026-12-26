# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --add (and tests given while a run goes on): more tests for the run that is going on."""
import os
from pathlib import Path

from driver import cases, inventory, project
from driver.cases import SECRET
from driver.lists import Lists
from driver.valid import mistakes
from running.choosing import absent, chosen, excluded
from running.told import tell_run


def add(a, asked):
    """Gives the run that is going on more tests. What a device has already it doesn't get twice; one that wasn't in the run
    joins it. False when the run ended meanwhile."""
    points = cases.points(a.out)
    start, folder = points[0], points[0]['options']['project']
    if a.project and Path(a.project).resolve() != Path(folder).resolve():
        raise SystemExit(f'a run of {Path(folder).name} is going on there: wait for it, or give this one a folder of its own with --out')
    if a.first != '1': raise SystemExit('--from goes with the start of a run')
    if any(SECRET.search(k) for k in a.given): raise SystemExit('a password goes with the start of a run, or into the environment before it: what is added is written down')
    if a.place is not None and a.place < 1: raise SystemExit(f'--place {a.place}: the places in the line start at 1, which is next')
    place = a.place or int(a.next)
    lists = Lists(project.Project(folder).folder).add(asked)
    if lists.wrong: raise SystemExit('\n'.join(lists.wrong))
    own = {k: v for k, v in a.given.items() if start['options']['given'].get(k) != v}
    for job in lists.jobs: job.sideways, job.values = job.sideways or a.sideways, {**own, **job.values}

    there = {name: job['serial'] for name, job in start['jobs'].items()}
    without = excluded(a.exclude, folder)
    names = a.device or lists.devices
    use = {name: there[name] for name in names or there if name in there}
    if others := [d for d in names if d not in there]:
        called = {serial: name for name, serial in there.items()}
        use.update({called.get(serial, name): serial for name, serial in chosen(others, folder, without).items()})
    use = {name: serial for name, serial in use.items() if serial not in without}
    if not use: raise SystemExit('no device is left: --exclude-devices leaves out all of them')
    if missing := [d for d in absent(names, folder, without) if d not in use]: print(f"not connected, so not tested: {', '.join(missing)}")

    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    begun = {(p['device'], p['test']) for p in points if p.get('event') in ('begins', 'ends')}
    # with --next or --place one that still waits is moved there; with another app, one that is over is done again
    had = lambda name, job: not a.install and ((name, job.name) in begun or not place and job.name in has.get(name, []))
    its, devices = project.Project(folder), inventory.Devices(folder)
    its.app    # reads the project's own steps, which say what they need
    for name, serial in use.items():
        if old := [job.name for job in lists.jobs if had(name, job)]: print(f"{name} has already: {', '.join(old)}")
        for job in lists.jobs:
            if why := devices.why_not(serial, job.file, its): print(f'{name} leaves out {job.name}: {why}')
    gets = {job.name: [name for name, serial in use.items() if not had(name, job) and not devices.why_not(serial, job.file, its)] for job in lists.jobs}
    jobs = [job for job in lists.jobs if gets[job.name]]
    if not jobs: print('nothing was added; --fixed does again what failed'); return True
    joins = {name: serial for name, serial in use.items() if name not in there and any(name in d for d in gets.values())}
    if joins: print(f"joins the run: {', '.join(joins)}")
    # the run works with the environment it was started in: what was set since doesn't reach it
    new = {name: os.environ.pop(name) for name in its.settings if name in os.environ and name not in start.get('settings', its.settings)}
    lacks = {job.name: wrong for job in jobs if new and (wrong := [m for m in mistakes(job.file, its, {*start['options']['given'], *job.values}) if any(n in m for n in new)])}
    os.environ.update(new)
    if lacks: raise SystemExit(f"nothing was added: {', '.join(lacks)} needs {', '.join(sorted(n for n in new if any(n in m for wrong in lacks.values() for m in wrong)))}, set since the run was started. Start it when the run is over")
    # a run whose core knew only true and false here takes any place for the next one
    what = {'next': place, 'joins': joins, 'add': [{**job.told(), 'name': job.name, 'title': job.title(), 'devices': gets[job.name]} for job in jobs]}
    if a.install: print(f"each device gets the new app after the test it is in{'' if a.recheck_failed else '; what passed before is done again at the end'}")
    return tell_run(a, 'comes next' if place == 1 else f'at place {place} in the line' if place else 'added to the run that is going on', jobs, what)


def do(a):
    """--add."""
    if not cases.running(a.out, cases.points(a.out)): raise SystemExit('no run is going on: start one with these tests')
    if not add(a, a.add): raise SystemExit('the run ended just then: start one with these tests')
