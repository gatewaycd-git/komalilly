# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --remove: takes tests out of the run that is going on."""
from driver import cases, project
from driver.lists import Lists
from running.choosing import excluded
from running.told import tell_run


def remove(a):
    """Takes tests out of the run that is going on, those a device didn't begin yet or has to check again. Nothing else notices."""
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on')
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    names = list(has) if a.device in (None, ['all']) else a.device
    if unknown := [d for d in names if d not in has]: raise SystemExit(f"{', '.join(unknown)} is not in this run; its devices: {', '.join(has)}")
    if a.exclude:
        without = excluded(a.exclude, points[0]['options']['project'])
        names = [d for d in names if points[0]['jobs'][d]['serial'] not in without]
        if not names: raise SystemExit('no device is left: --exclude-devices leaves out all of them')
    begun = {(p['device'], p['test']) for p in points if p.get('event') in ('begins', 'ends')}
    asked, known = set(a.remove), {test for d in has for test in has[d]}
    # a test by its name takes all its variations; a list, what is in it
    lists = Lists(project.Project(points[0]['options']['project']).folder)
    for name in a.remove:
        if not any(name in (test, test.split(' (')[0]) for test in known): asked |= {job.name for job in lists.add([name]).jobs}
    meant = {test for test in known if test in asked or test.split(' (')[0] in asked}
    again = {p['device']: p['tests'] for p in points if p.get('event') == 'owes'}    # as it stood last
    waits = {d: [test for test in has[d] if test in meant and ((d, test) not in begun or test in again.get(d, {}))] for d in names}
    for d in names:
        if done := [test for test in has[d] if test in meant and test not in waits[d]]: print(f"{d} has begun or done already, which stays: {', '.join(done)}")
    if not any(waits.values()): print('nothing was taken out' + ('' if meant else f"; waiting are {', '.join(sorted(t for d in names for t in has[d] if (d, t) not in begun)) or 'none'}")); return
    gone = sorted({test for tests in waits.values() for test in tests})
    if not tell_run(a, '', [], {'remove': gone, 'devices': [d for d in names if waits[d]]}): raise SystemExit('the run ended just then')
    for d, tests in waits.items():
        if new := [t for t in tests if (d, t) not in begun]: print(f"taken out on {d}: {', '.join(new)}")
        if old := [t for t in tests if (d, t) in begun]: print(f"not checked again on {d}: {', '.join(old)}")


def do(a): remove(a)
