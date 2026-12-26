# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --core: the run that is going on takes the driver's code as it is now, on all its devices or on some first; and
the way back (--core back). One swap at a time: the lock is the frame's (frame.py begin_swap)."""
import time
from pathlib import Path

import frame
from driver import cases, core, disk, home
from running.told import tell_run

SPEAKS = {'actions': 1}


def in_words(swap):
    """The swap in flight, and how it ends."""
    if swap['kind'] == 'trial':
        return (f"trial core {swap['core']} on {', '.join(swap['devices'])} since {swap['at']}: \"--core {swap['core']}\" gives it to all devices, "
                '"--core back" takes it back')
    return f"core {swap['core']} is on its way to {', '.join(swap['devices'])} since {swap['at']}: it is through once each has begun a test in it; \"--core back\" goes back to {swap['from']}"


def devices_of(points, named):
    """The run's devices, and those of them that were named (by name or serial; none: [])."""
    serials = {name: job['serial'] for name, job in points[0].get('jobs', {}).items()}
    for p in points:
        if p.get('event') == 'joined': serials[p['device']] = p['serial']
        elif p.get('event') == 'moved' and p.get('device') in serials: serials[p['device']] = p['serial']
    if not named or 'all' in named: return list(serials), []
    found = [next((d for d, serial in serials.items() if x in (d, serial)), None) for x in named]
    unknown = [x for x, d in zip(named, found) if d is None]
    if unknown: raise SystemExit(f"{', '.join(unknown)} is not in this run; its devices: {', '.join(serials)}")
    return list(serials), list(dict.fromkeys(found))


def snapshot_now(a, points):
    """The core as the driver's files are now; the run goes on as it is when that can't be one."""
    # what a device's process is handed is only between a run and a core on trial in it: a whole run hands it to itself
    mine = lambda formats: {k: v for k, v in formats.items() if k not in ('frame', 'run') and (a.device or k != 'device')}
    try: wrong = frame.differs(mine(points[0].get('speaks') or {}), mine(home.formats()))
    except (OSError, SyntaxError, ValueError) as e: wrong = f'its formats can not be read: {e}'
    if wrong:    # the new core would misread what the run wrote down so far, or what is told to it
        raise SystemExit(f'the run goes on as it is: the driver as it is now speaks other formats than the run ({wrong}, the run\'s against '
                         "now's). The next run takes it by itself")
    its_frame = Path(a.out, frame.COPY, points[0].get('frame') or '-')    # the copy of the frame the run uses
    running = None
    if a.device:    # on trial it works with the run's own packages as the run has them; a whole run takes those of now
        its = next((p['running']['set'] if p.get('event') != 'running' else p['set'] for p in reversed(points) if p.get('running') or p.get('event') == 'running'), '-')
        running = Path(a.out, home.RUNNING, its).resolve()
    try: return core.snapshot(a.out, frame_in=its_frame.resolve() if its_frame.exists() else None, running=running if running and running.exists() else None)
    except core.CoreError as e:
        # for the run's record, so that watch-out.py and others can say so. Not in fixed.jsonl: every device leaves its
        # test when something comes in there
        try: disk.append_json(Path(a.out, 'core', 'refused.jsonl'), {'at': time.strftime('%H:%M:%S'), 'why': str(e)})
        except OSError: pass    # the run then doesn't hear of it; it goes on as it is all the same
        raise SystemExit(f'the run goes on as it is: {e}') from None


def tell(a, points, swap, more, instead_of=None):
    """Writes the swap down as the one in flight, and tells the run. When the run can't be told, there is no swap."""
    try: there, said = frame.begin_swap(a.out, points, swap, instead_of)
    except OSError as e: raise SystemExit(f'the run goes on as it is: the swap could not be written down: {e}') from None
    if there: raise SystemExit(f'one core swap at a time: {in_words(there)}')
    if said: print(said)
    done = False
    try: done = tell_run(a, '', [], {'core': swap['core'], **more})
    finally:
        if not done:    # as it was before: a trial that goes on stays the one in flight
            frame.end_swap(a.out)
            if instead_of: frame.begin_swap(a.out, points, instead_of)
    if not done: raise SystemExit('the run ended just then: the next run takes the driver as it is then, by itself')


def go_back(a, points, now_in, flight, every):
    """--core back: always allowed. A trial ends, and its tests are done again; a swap on its way to all is turned
    round; and without one in flight the run goes back to the core it had before."""
    if flight:
        on = flight['devices'] if flight['kind'] == 'trial' else flight.get('trial', [])
        tell(a, points, {'core': flight['from'], 'from': flight['core'], 'kind': 'back', 'devices': flight['devices']}, {'back': True, 'on': on}, flight)
        print(f"core {flight['core']} is taken back: {', '.join(flight['devices'])} goes on in core {flight['from']}"
              + (', and does again there what was done on trial' if on else ''))
        return
    before = next((p.get('from') for p in reversed(points) if p.get('event') == 'carried on' and p.get('from') not in ('', None, now_in)), '')
    if not before: raise SystemExit(f'there is no core to go back to: this run has had {now_in} only')
    if not core.is_whole(core.folder(a.out, before), before): raise SystemExit(f'the core before, {before}, is not there any more: the run goes on in {now_in}')
    tell(a, points, {'core': before, 'from': now_in, 'kind': 'back', 'devices': every}, {'back': True})
    print(f'the run goes back to core {before}: each device ends the test it is in first')


def swap_core(a):
    """--core: the run that is going on takes the driver's code as it is now. Each device ends the test it is in first;
    with "now" they stop where they are and do that test again, or go on in it when its steps stand by themselves. With
    -d only those devices take it, on trial. A snapshot that can't run is refused, and the run goes on as it is."""
    points = cases.points(a.out)
    if a.fallback_after is not None:
        if not a.device or a.core == 'back': raise SystemExit('--fallback-after goes with --core and -d, for a core that some devices try first')
        if a.fallback_after < 1: raise SystemExit('--fallback-after takes the number of tests, 1 or more')
    if not cases.running(a.out, points): raise SystemExit('no run is going on: the next run takes the driver as it is then, by itself')
    if 'core' not in points[0]: raise SystemExit('this run was started before a run could change its core: it goes on as it is, and the next run takes the new one')
    now_in = next((p.get('core') or p.get('to') for p in reversed(points) if p.get('event') in ('started', 'carried on') or p.get('event') == 'core'), '')
    if a.core == 'back' and a.device: raise SystemExit('"--core back" is for all devices that have the new core: give it without -d')
    every, on = devices_of(points, a.device)
    flight = frame.swap_now(a.out, points)
    if a.core == 'back': go_back(a, points, now_in, flight, every); return
    on_trial = flight and flight['kind'] == 'trial'
    if a.core not in ('', 'now') and not (on_trial and a.core == flight['core']):
        raise SystemExit(f'--core takes nothing, "now", "back", or the ID of the core on trial; not {a.core}' + (f'. In flight: {in_words(flight)}' if flight else ''))
    if set(on) == set(every): on = []    # all of them: no trial
    if flight and (on or not on_trial): raise SystemExit(f'one core swap at a time: {in_words(flight)}')
    if a.fallback_after and not on: raise SystemExit('--fallback-after is for a core that some of the devices try first, and these are all of them')
    if on and 'frame' not in points[0]: raise SystemExit('this run was started before a core could be tried on some devices first: --core gives it to all of them')
    if on_trial and a.core == flight['core']: new = a.core
    else:
        new = snapshot_now(a, points)
        if on_trial and new != flight['core']:
            raise SystemExit(f"one core swap at a time: the driver's files are another core by now ({new}) than the one on trial. {in_words(flight)}")
    if new == now_in: print(f'the run has this core already ({new})'); return
    if on:
        tell(a, points, {'core': new, 'from': now_in, 'kind': 'trial', 'devices': on}, {'on': on, 'fallback': a.fallback_after or 0, 'now': a.core == 'now'})
        print(f"core {new} is on trial on {', '.join(on)}, " + ('which stops where it is' if a.core == 'now' else 'from the next test on') + f"; the others keep {now_in}. What it does there is counted apart"
              + (f'. After trouble in {a.fallback_after} test{"s" if a.fallback_after > 1 else ""} a device goes back by itself' if a.fallback_after else '')
              + '. --core gives it to all, "--core back" takes it back')
        return
    trial = flight['devices'] if on_trial else []
    tell(a, points, {'core': new, 'from': now_in, 'kind': 'all', 'devices': every, 'trial': trial}, {'now': a.core == 'now'}, flight)
    print(f'core {new} is taken: ' + ('every device stops where it is, puts back what its test took away, and does that test again in the new core (one whose steps stand by themselves goes on where it was)'
                                     if a.core == 'now' else 'each device ends the test it is in, then the run goes on in the new core'))


def do(a): swap_core(a)
