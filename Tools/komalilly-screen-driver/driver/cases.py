# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""All there is to know of a check that didn't pass, in one place: what was done before it, what the screen and the app's
log said, and how the other devices did. And a way to sleep until there is one (--wait), for whoever sees to the fixes."""
import json
import os
import re
import time
from pathlib import Path

from driver import history, remedies

SECRET = re.compile('PASSWORD|SECRET|TOKEN|KEY', re.I)    # values that are never written down
CUT_OFF = 60    # seconds without a sign from the run: run.py gives one every other second


def points(out):
    """All a run has told; None when there was none."""
    try: lines = Path(out, 'points.jsonl').read_text(encoding='utf8').splitlines()
    except OSError: return None
    found = []
    for line in lines:
        try: found.append(json.loads(line))
        except ValueError: continue    # half written yet, or as the run was cut off
    if found and 'jobs' in found[0]:    # devices that joined it later count as those it began with
        for p in found:
            if p.get('event') != 'joined' or p['device'] in found[0]['jobs']: continue
            found[0]['jobs'][p['device']] = {'serial': p['serial'], 'tests': []}
            found[0]['devices'].append(p['device'])
            found[0]['absent'] = [d for d in found[0].get('absent', []) if d != p['device']]
    return found


def running(out, told):
    """Whether the run that told this is still going on."""
    if not told or told[-1].get('event') == 'done': return False
    try: return time.time() - Path(out, 'alive').stat().st_mtime < CUT_OFF
    except OSError: return False


def paused(told):
    """The devices of a run that --pause stopped after a test, or is about to."""
    return next((p['devices'] for p in reversed(told or []) if p.get('event') == 'paused'), [])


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
    lines += part('on the screen:', lambda: list(dict.fromkeys(x[:100] for x in device.look().labels()))[:40])
    lines += part("the app's log:", lambda: log(device))
    hidden = {str(v) for k, v in (*os.environ.items(), *(test.values if test else {}).items()) if SECRET.search(k) and len(str(v)) > 3}
    text = '\n'.join(lines)
    for value in hidden: text = text.replace(value, '***')
    try: beside(check['picture']).write_text(text, encoding='utf8')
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
    items = [x for x in remedies.read(out) if x['open'] and (not names or x['test'] in names or x['test'].split(' (')[0] in names)]
    return '\n\n'.join(case(out, x['test'], x['check']) for x in items) or 'nothing is open'


def news(told, known):
    """What somebody should hear of, as {key: point}: each failure once, however many devices have it, and again only
    when it comes back after a fix; a device that was given up or left with tests to do; the end."""
    found, fixes = {}, {}
    run = f"{told[0]['at']} {told[0].get('run', '')}" if told else ''
    for p in told:
        if p.get('event') == 'fixed':
            for test in p['tests']: fixes[test] = fixes.get(test, 0) + 1
        elif p.get('event') == 'again' and p['gave_up']: found[f"{run} {p['device']} given up"] = p
        elif p.get('event') == 'left' and p['why']: found[f"{run} {p['device']} left {p['at']}"] = p
        elif p.get('event') == 'done': found[f'{run} done'] = p
        elif p.get('result') in ('FAIL', 'STUCK'): found.setdefault(f"{run} {p['test']} {p['check']} {p.get('fix', 0)}", p)
    return {k: p for k, p in found.items() if k not in known}


def wait(out, for_start=600):
    """Says nothing until there is news, then tells it and ends: 1 when something needs a fix, 0 when the run passed."""
    path, began = Path(out, 'told.json'), time.time()
    while True:
        try: known = set(json.loads(path.read_text(encoding='utf8')))
        except (OSError, ValueError): known = set()
        told = points(out) or []
        new = news(told, known)
        if new: break
        if resting(told) and running(out, told): print('the run is paused: --resume goes on with it'); return 0
        if told and told[-1].get('event') != 'done' and not running(out, told):
            if time.time() - began > CUT_OFF: print('the run was cut off: --resume goes on with it'); return 1
        elif not running(out, told) and time.time() - began > for_start: print('no run was started'); return 1
        time.sleep(2)
    path.write_text(json.dumps(sorted(known | set(new))[-2000:], ensure_ascii=False), encoding='utf8')
    end = None
    for p in new.values():
        if p.get('event') == 'done': end = p['result']
        elif p.get('event') == 'again': print(f"{p['device']} was given up: {p['why']}\n")
        elif p.get('event') == 'left': print(f"{p['device']} left the run at {p['at']}, the others go on: {p['why']}\nit comes back with --fixed, once it is well\n")
        else: print(case(out, p['test'], p['check']) + '\n')
    if end is None: return 1
    left = [remedies.line(x) for x in remedies.read(out)]
    absent = ', '.join((points(out) or [{}])[0].get('absent', []))
    print('\n'.join([*left, f'the run is over: {end}' + (f'; not connected, so not tested: {absent}' if absent else '')]))
    return 0 if end == 'PASSED' else 1
