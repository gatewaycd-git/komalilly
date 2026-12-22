# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --core: the run that is going on takes the driver's code as it is now."""
import time
from pathlib import Path

import frame
from driver import cases, core, disk
from parts.told import tell_run


def swap_core(a):
    """--core: the run that is going on takes the driver's code as it is now. Each device ends the test it is in first;
    with "now" they stop where they are and do that test again from its start. A snapshot that can't run is refused,
    and the run goes on as it is."""
    if a.core not in ('', 'now'): raise SystemExit(f'--core takes nothing, or "now"; not {a.core}')
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on: the next run takes the driver as it is then, by itself')
    if 'core' not in points[0]: raise SystemExit('this run was started before a run could change its core: it goes on as it is, and the next run takes the new one')
    try: wrong = frame.differs(points[0].get('speaks') or {}, frame.formats())
    except (OSError, SyntaxError, ValueError) as e: wrong = f'its formats can not be read: {e}'
    if wrong:    # the new core would misread what the run wrote down so far, or what is told to it
        raise SystemExit(f'the run goes on as it is: the driver as it is now speaks other formats than the run ({wrong}, the run\'s against '
                         "now's). The next run takes it by itself")
    now_in = next((p.get('core') or p.get('to') for p in reversed(points) if p.get('event') in ('started', 'carried on', 'core')), '')
    try: new = core.snapshot(a.out)
    except core.CoreError as e:
        # for the run's record, so that watch-out.py and others can say so. Not in fixed.jsonl: every device leaves its
        # test when something comes in there
        try: disk.append_json(Path(a.out, 'core', 'refused.jsonl'), {'at': time.strftime('%H:%M:%S'), 'why': str(e)})
        except OSError: pass    # the run then doesn't hear of it; it goes on as it is all the same
        raise SystemExit(f'the run goes on as it is: {e}') from None
    if new == now_in: print(f'the run has this core already ({new})'); return
    if not tell_run(a, '', [], {'core': new, 'now': a.core == 'now'}): raise SystemExit('the run ended just then: the next run takes the new core by itself')
    print(f'core {new} is taken: ' + ('every device stops where it is, puts back what its test took away, and does that test again from its start in the new core'
                                     if a.core == 'now' else 'each device ends the test it is in, then the run goes on in the new core'))


def do(a): swap_core(a)
