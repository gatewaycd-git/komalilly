# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""All there is to know of a check that didn't pass, in one place: what was done before it, what the screen and the app's
log said, and how the other devices did. And a way to sleep until there is one (--wait), for whoever sees to the fixes."""
import os
import re
import time
from pathlib import Path

from driver import disk

# running/ (the run's own packages) is only taken where it is used: it can change during a run

SECRET = re.compile('PASSWORD|SECRET|TOKEN|KEY', re.I)    # values that are never written down
CUT_OFF = 60    # seconds without a sign from the run: run.py gives one every other second


def points(out):
    """All a run has told; None when there was none. A line that is half written yet, or was as the run was cut off,
    is left out."""
    if not Path(out, 'points.jsonl').exists(): return None
    found = disk.json_lines(Path(out, 'points.jsonl'))
    if found and 'jobs' in found[0]:    # devices that joined it later count as those it began with
        for p in found:
            if p.get('event') != 'joined' or p['device'] in found[0]['jobs']: continue
            found[0]['jobs'][p['device']] = {'serial': p['serial'], 'tests': []}
            found[0]['devices'].append(p['device'])
            found[0]['absent'] = [d for d in found[0].get('absent', []) if d != p['device']]
    return found


def running(out, told):
    """Whether the run that told this is still going on. A run whose program is gone isn't, at once: before
    (21 Dec), a run killed from outside (timeout, a closed window) counted as going on for CUT_OFF more seconds, and
    what was told to it then (--add, --fixed) went nowhere: "has already" for a test nobody would ever end."""
    if not told or told[-1].get('event') == 'done': return False
    if gone(out): return False
    try: return time.time() - Path(out, 'alive').stat().st_mtime < CUT_OFF
    except OSError: return False


def gone(out):
    """Whether the program of the run in out is known to be gone. Its number is in out/alive (run.py writes it as the
    run starts); without one, or when it can't be told, False: then only the time since its last sign counts."""
    try: pid = int(Path(out, 'alive').read_text(encoding='utf8').strip() or 0)
    except (OSError, ValueError): return False
    return bool(pid) and lives(pid) is False


def lives(pid):
    """True or False when that can be told for the program with this number; None when it can't."""
    if os.name == 'nt':
        import ctypes
        kernel = ctypes.WinDLL('kernel32', use_last_error=True)
        handle = kernel.OpenProcess(0x00100000, False, pid)    # SYNCHRONIZE: only to look whether it has ended
        if not handle: return False if ctypes.get_last_error() == 87 else None    # 87: no such program
        try: return kernel.WaitForSingleObject(handle, 0) == 0x102    # WAIT_TIMEOUT: it hasn't ended
        finally: kernel.CloseHandle(handle)
    try: os.kill(pid, 0)
    except ProcessLookupError: return False
    except OSError: return None    # there, but somebody else's
    return True


def paused(told):
    """The devices of a run that --pause stopped after a test, or is about to."""
    return next((p['devices'] for p in reversed(told or []) if p.get('event') == 'paused'), [])


def at_work(told):
    """The devices of a run that is going on whose screen it uses: not those it is through with or that left in trouble,
    nor those that are paused and ended the test they were in."""
    last = {name: None for name in told[0].get('jobs', {})}
    for p in told:
        if p.get('event') in ('joined', 'begins', 'ends', 'left') or p.get('gave_up'): last[p['device']] = p
    waits = paused(told)
    def free(name, p):
        if p and p.get('gave_up'): return True
        if p and p['event'] == 'left': return bool(p.get('finished') or p.get('why')) or name in waits    # else it comes right back
        return name in waits and (not p or p['event'] != 'begins')
    return [name for name, p in last.items() if not free(name, p)]


def through(told):
    """{(device, test)} of a run that was cut off: what passed the last time it was done, and didn't have to pass again."""
    last, owed = {}, {}
    for p in told:
        if p.get('event') == 'begins': last[p['device'], p['test']] = None    # cut off in it, unless its end follows
        elif p.get('event') == 'ends': last[p['device'], p['test']] = p['result']
        elif p.get('event') == 'owes': owed[p['device']] = p['tests']
    return {(device, test) for (device, test), result in last.items() if result == 'passed' and test not in owed.get(device, {})}


def resting(told):
    """Whether nothing is done in the run until --resume; the point that says so."""
    last = next((p for p in reversed(told or []) if p.get('event') in ('paused', 'rests', 'done')), {})
    return last if last.get('event') == 'rests' else None


# --- on the device, as the check is made

def keep(device, check):
    """Writes down what is gone a moment later, beside the picture. It must never make things worse."""
    if not check['picture']: return    # the device answers nothing at all
    def part(what, get):
        try: return [what, *(f'  {x}' for x in get())]
        except Exception as e: return [what, f'  not known: {type(e).__name__}: {e}'[:200]]
    test = device.test
    lines = part('what was done:', lambda: test.told[-8:])
    lines += part('on the screen:', lambda: list(dict.fromkeys(f'{n.label[:100]}  {n.box}' for n in device.look().nodes if n.label))[:60])
    lines += part("the app's log:", lambda: log(device))
    hidden = {str(v) for k, v in (*os.environ.items(), *(test.values if test else {}).items()) if SECRET.search(k) and len(str(v)) > 3}
    text = '\n'.join(lines)
    for value in hidden: text = text.replace(value, '***')
    try: disk.write(beside(check['picture']), text)
    except OSError as e: print(f'    the case was not kept: {e}')


# what Android itself says in every app's name
NOISE = re.compile(r'[WEF]/(HWUI|OpenGLRenderer|WindowOnBack|Gralloc|cr_|EGL|Choreographer|libc)|inline cache|Cleared Reference|Suspending all threads|CPU variant')


def log(device):
    """The last lines of the app's own process."""
    pid = device.sh(f'pidof {device.pkg}').split()
    if not pid: return ['the app is not running']
    said = [x for x in device.sh(f'logcat -d -v time --pid={pid[0]} -t 300').splitlines() if '\tat ' not in x and not NOISE.search(x)]    # not where in the code
    notice = (device.project.said.get('notices') or {}).get('pattern') or '$^'
    worth = [x[:220] for x in said if re.search(r' [WEF]/', x) or re.search(notice, x)]
    return (worth or [x[:220] for x in said])[-12:]


def beside(picture): return Path(str(picture) + '.txt')


# --- afterwards

def case(out, test, check):
    """One check that didn't pass, with everything, as text."""
    from running import history, remedies
    told = points(out) or []
    of_test = [p for p in told if p.get('test') == test]
    last = {p['device']: p for p in of_test if p.get('check') == check}
    ended = {p['device']: p['result'] for p in of_test if p.get('event') == 'ends'}    # passed since: a check like "could get on" comes only once
    bad = [p for p in last.values() if p['result'] != 'PASS' and ended.get(p['device']) != 'passed']
    item = next((x for x in remedies.read(out) if (x['test'], x['check']) == (test, check)), None)
    if not bad: return f'{test}: "{check}" passes now, or did not come yet'
    lines = [remedies.line(item) if item else f"{', '.join(p['device'] for p in bad)}: {check} ({test})"]
    whys = {}
    for p in bad: whys.setdefault(p['why'][:600], []).append(p['device'])
    for why, devices in whys.items(): lines.append(f"  {bad[0]['result']} on {', '.join(devices)}: {why or 'it says nothing'}")
    for p in bad:
        first = history.guess(out, test, check, p['device'])
        if first and f'  first guess: {first}' not in lines: lines.append(f'  first guess: {first}')
    passed = [d for d, how in ended.items() if how == 'passed'] if check == remedies.GOT_ON else [d for d, p in last.items() if p['result'] == 'PASS']
    jobs = [j for its in (told[0].get('jobs') or {}).values() for j in its['tests']] + [j for p in told if p.get('event') == 'fixed' for j in p.get('add', [])]
    file = next((j['file'] for j in jobs if Path(j['file']).stem == test.split(' (')[0]), '')
    has = next((p['of'] for p in reversed(told) if 'of' in p), {})    # which tests each device has to do
    waits = [d for d, tests in has.items() if test in tests and d not in last and d not in passed]
    lines.append(f"  passed on: {', '.join(passed) or 'none'}" + (f"; not there yet: {', '.join(waits)}" if waits else ''))
    lines.append(f"  app: {bad[0]['app']}; test: {file}")
    try: lines += ['  ' + x for x in beside(bad[0]['picture']).read_text(encoding='utf8').splitlines()]
    except OSError: pass
    lines.append(f"  picture: {bad[0]['picture']}")
    return '\n'.join(lines)


def why(out, names):
    """The cases still open, of all tests or of those named."""
    from running import remedies
    items = [x for x in remedies.read(out) if x['open'] and (not names or x['test'] in names or x['test'].split(' (')[0] in names)]
    return '\n\n'.join(case(out, x['test'], x['check']) for x in items) or 'nothing is open'


def news(told, known):
    """What somebody should hear of, as {key: point}: each failure once per device and cause, and again when it comes
    back after a fix; a device started again in a test, given up or left with tests to do; a module that could not put
    back what it did; each device's end of each test; the end.
    (19 Dec, the owner: a failure was told once "however many devices have it", keyed by its check alone, so other
    devices stopping on the same check, mostly "could get on with the test", for other reasons, were never told; nor
    were restarted devices, failed put-backs or results. Nothing that went wrong may be left untold.)"""
    found, fixes = {}, {}
    run = f"{told[0]['at']} {told[0].get('run', '')}" if told else ''
    for p in told:
        event = p.get('event')
        if event == 'fixed':
            for test in p['tests']: fixes[test] = fixes.get(test, 0) + 1
        elif event == 'again': found[f"{run} {p['device']} again {p['at']}"] = p
        elif event == 'left' and p['why']: found[f"{run} {p['device']} left {p['at']}"] = p
        elif event == 'running' and p['why']: found[f"{run} running {p['at']}"] = p
        elif event == 'module': found[f"{run} {p['device']} module {p['at']}"] = p
        elif event == 'asks': found[f"{run} {p['device']} asks {p['at']}"] = p
        elif event == 'core failed': found[f"{run} core {p['to']} failed {p['at']}"] = p
        elif event == 'trial' and p['trouble']: found[f"{run} {p['device']} trial {p['core']} {p['trouble']} {p['at']}"] = p
        elif event == 'trial over': found[f"{run} {p['device']} trial over {p['at']}"] = p
        elif event == 'ends': found[f"{run} {p['device']} {p['test']} ends {p['at']}"] = p
        elif event == 'done': found[f'{run} done'] = p
        elif p.get('result') in ('FAIL', 'STUCK'):
            cause = str(p.get('why', ''))[:80]
            found.setdefault(f"{run} {p['device']} {p['test']} {p['check']} {p.get('fix', 0)} {cause}", p)
    return {k: p for k, p in found.items() if k not in known}


def remembered(known, new, run, most=2000):
    """What is kept of all that was told, the newest last: everything of this run, and the newest of those before it.
    (26 Dec: the list was cut in the order of the alphabet, so in a long run the same old news came back every time.)"""
    every = list(dict.fromkeys([*known, *new]))
    before = [k for k in every if not k.startswith(run)]
    return [*before[-most:], *(k for k in every if k.startswith(run))]


def wait(out, for_start=600):
    """Says nothing until there is news, then tells it and ends: 1 when something needs a fix, 0 when the run passed."""
    path, began = Path(out, 'told.json'), time.time()
    while True:
        known = disk.read_json(path, [])
        told = points(out) or []
        new = news(told, set(known))
        if new: break
        if resting(told) and running(out, told): print('the run is paused: --resume goes on with it'); return 0
        if told and told[-1].get('event') != 'done' and not running(out, told):
            if time.time() - began > CUT_OFF: print('the run was cut off: --resume goes on with it'); return 1
        elif not running(out, told) and time.time() - began > for_start: print('no run was started'); return 1
        time.sleep(2)
    try: disk.write_json(path, remembered(known, new, f"{told[0]['at']} {told[0].get('run', '')} "))
    except OSError as e: print(f'(what was told is not remembered, so it may be told once more: {e})')
    end, cases, trouble = None, set(), False
    for p in new.values():
        event = p.get('event')
        if event == 'done': end = p['result']
        elif event == 'ends':
            print(f"{p['device']}: {p['test']} {p['result']} at {p['at']}")
            trouble |= p['result'] != 'passed'
        elif event == 'again' and p['gave_up']: print(f"{p['device']} was given up: {p['why']}\n"); trouble = True
        elif event == 'again': print(f"{p['device']} is started again at {p['at']}, its test done again: {p['why']}\n"); trouble = True
        elif event == 'trial':
            print(f"{p['device']}: trial core {p['core']}, trouble in {p['trouble']}" + (f" of {p['of']}" if p['of'] else '') + f": {p['in']}: {p['why']}\n"); trouble = True
        elif event == 'trial over':
            print(f"{p['device']}: trial core {p['core']} {p['how']} at {p['at']}" + (f", after {p['why']}" if p['why'] else '')
                  + (f"; done again: {', '.join(p['again'])}" if p['again'] else '') + '\n'); trouble |= p['how'] == 'fell back'
        elif event == 'running': print(f"at {p['at']}: {p['why']}\n"); trouble = True
        elif event == 'module': print(f"{p['device']}: {p['why']}\n"); trouble = True
        elif event == 'asks': print(f"{p['device']} needs somebody at {p['at']}: {p['why']}\n"); trouble = True
        elif event == 'core failed':
            print(f"at {p['at']}: {p['why']}: " + (f"the run goes on in core {p['back_to']}, which it had" if p['back_to'] else 'the run stopped there; --resume goes on with it') + '\n'); trouble = True
        elif event == 'left': print(f"{p['device']} left the run at {p['at']}, the others go on: {p['why']}\nit comes back with --fixed, once it is well\n"); trouble = True
        else:
            trouble = True
            print(f"{p['result']} on {p['device']} at {p['at']}, step {p.get('step', '?')}: {p['check']} ({p['test']}): {p['why'] or 'it says nothing'}")
            if (p['test'], p['check']) not in cases:    # the whole case once, with every device it is on
                cases.add((p['test'], p['check']))
                print(case(out, p['test'], p['check']) + '\n')
    if end is None: return 1 if trouble else 0
    from running import remedies
    left = [remedies.line(x) for x in remedies.read(out)]
    absent = ', '.join((points(out) or [{}])[0].get('absent', []))
    print('\n'.join([*left, f'the run is over: {end}' + (f'; not connected, so not tested: {absent}' if absent else '')]))
    return 0 if end == 'PASSED' else 1
