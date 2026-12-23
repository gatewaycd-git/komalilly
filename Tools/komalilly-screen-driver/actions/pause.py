# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --pause and --resume."""
from driver import cases
from running.told import tell_run


def pause(a, on):
    """Lets the devices of the run that is going on rest after the test each is in, or (not on) go on with what is left."""
    points = cases.points(a.out)
    has = points[0]['jobs']
    names = list(has) if a.device in (None, ['all']) else a.device
    if unknown := [d for d in names if d not in has]: raise SystemExit(f"{', '.join(unknown)} is not in this run; its devices: {', '.join(has)}")
    was = cases.paused(points)
    change = [d for d in names if (d in was) != on]
    if not change: print('paused already' if on else 'nothing is paused'); return
    everything = set(names) == set(has)    # also devices that join meanwhile
    if not tell_run(a, '', [], {'pause': on, 'devices': [] if everything else change}): raise SystemExit('the run ended just then')
    if not on: print(f"goes on: {', '.join(change)}"); return
    now = {}
    for p in points:
        if p.get('event') == 'begins': now[p['device']] = p['test']
        elif p.get('event') in ('ends', 'left'): now.pop(p['device'], None)
    for d in change: print(f'{d} ' + (f'ends {now[d]} first, then it is paused' if d in now else 'is paused'))
    print('--resume goes on with the rest, also after this run was ended')


DONE = 'done'


def do(a):
    """--pause and --resume. Done here, unless --resume finds the run gone: then it goes on with what that run left
    (as --again does)."""
    told = cases.points(a.out)
    if cases.running(a.out, told): pause(a, a.pause); return DONE
    # nothing to do is no mistake: it is said, and that is all
    if a.pause: print('no run is going on, so there is nothing to pause'); return DONE
    if not told: print('nothing is paused: there was no run yet'); return DONE
    if told[-1].get('event') == 'done': print('nothing is paused: the last run is over; --again does what did not pass'); return DONE
    a.again = True    # the run is gone: what it wrote down is enough to go on from
