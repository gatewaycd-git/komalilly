# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A run as a report to keep or hand on: one HTML page for people (--report-html), one JSON file for programs
(--report-json). Both say the same and are made from what the run told (points.jsonl), so a run that was cut off has one
too. They stay when the next run clears its pictures away: those of what didn't pass are inside the page."""
import base64
import html
import json
import time
from datetime import datetime, timedelta
from pathlib import Path

from driver import cases, disk

FORMAT = 1    # of the JSON: a higher one when something in it is called differently or is gone
FOLDER = 'reports'
WORDS = {'PASSED': 'Everything passed', 'FAILED': 'The app did something wrong', 'STUCK': 'Not everything could be tested',
         'CUT OFF': 'The run was cut off', 'RUNNING': 'The run is still going on'}
SAYS = {'passed': ('✓', 'passed'), 'failed': ('✗', 'failed'), 'stuck': ('!', 'stuck'), 'not finished': ('…', 'not finished'), 'not run': ('·', 'not run')}


class Clock:
    """The points only have the time of day; one that goes back is the next day's."""
    def __init__(self, day): self.day, self.last = datetime.strptime(day, '%Y-%m-%d'), None

    def at(self, said):
        t = datetime.strptime(said, '%H:%M:%S').time()
        now = datetime.combine(self.day, t)
        # devices tell at the same time, and not in order: only hours back is another day
        if self.last and self.last - now > timedelta(hours=12): self.day += timedelta(days=1); now += timedelta(days=1)
        self.last = now
        return now


def result_of(checks, ended):
    results = {c['result'] for c in checks}
    return 'failed' if 'FAIL' in results else 'stuck' if 'STUCK' in results or ended != 'passed' else 'passed'


def made_of(out, name):
    """The report of the last run in this folder, as it goes into the JSON. name: the app's. No serial numbers are in it."""
    points = cases.points(out)
    if not points or points[0].get('event') != 'started': raise SystemExit('there is no run to report on')
    start, clock = points[0], Clock(points[0]['run'])
    began = ended = clock.at(start['at'])
    tests = {test: {'name': test, 'title': title, 'devices': {}} for test, title in start['tests'].items()}
    devices = {d: {'name': d, 'android': '', 'screen': '', 'app': '', 'connected': True, 'finished': False, 'why': ''} for d in start['devices']}
    for d in start.get('absent', []): devices[d] = {'name': d, 'android': '', 'screen': '', 'app': '', 'connected': False, 'finished': False, 'why': 'not connected'}
    trouble, result = [], 'RUNNING' if cases.running(out, points) else 'CUT OFF'

    def on(p):
        """This test on this device."""
        for added in p.get('add', []): tests.setdefault(added['name'], {'name': added['name'], 'title': added['title'], 'devices': {}})
        test = tests.setdefault(p['test'], {'name': p['test'], 'title': p['test'], 'devices': {}})
        return test['devices'].setdefault(p['device'], {'result': 'not run', 'tries': 0, 'seconds': 0, 'checks': []})
    for d, names in start.get('of', {}).items():
        for test in names: on({'device': d, 'test': test})
    since = {}
    for p in points[1:]:
        ended = clock.at(p['at'])
        event = p.get('event', 'check')
        if p.get('device') in devices: devices[p['device']].update({k: p[k] for k in ('android', 'screen', 'app') if p.get(k)})
        if event == 'check':
            on(p)['checks'].append({k: p[k] for k in ('step', 'check', 'result', 'why', 'picture')})
        elif event == 'begins':    # once more: only the last try counts
            on(p).update(result='not finished', tries=on(p)['tries'] + 1,
                         checks=[c for c in on(p)['checks'] if c['step'] in p.get('goes_on', []) and c['result'] == 'PASS'])    # of one that goes on where it was
            since[p['device'], p['test']] = ended
        elif event == 'ends':
            on(p).update(result=result_of(on(p)['checks'], p['result']), seconds=round((ended - since.get((p['device'], p['test']), ended)).total_seconds()))
        elif event == 'of':    # what was taken out again before it began
            for name, test in tests.items():
                for d in [d for d, how in test['devices'].items() if how['result'] == 'not run' and name not in p['of'].get(d, [name])]: del test['devices'][d]
        elif event == 'skips': tests.get(p['test'], {'devices': {}})['devices'].pop(p['device'], None)
        elif event == 'fixed':
            for added in p.get('add', []): tests.setdefault(added['name'], {'name': added['name'], 'title': added['title'], 'devices': {}})
        elif event == 'again': trouble.append({'at': p['at'], 'device': p['device'], 'what': p['why'], 'done': 'given up' if p['gave_up'] else 'started again'})
        elif event == 'slow': trouble.append({'at': p['at'], 'device': p['device'], 'what': p['why'], 'done': 'went on'})
        elif event == 'left':
            devices[p['device']].update(finished=p['finished'], why=p['why'])
            if p['why']: trouble.append({'at': p['at'], 'device': p['device'], 'what': p['why'], 'done': 'given up'})
        elif event == 'trial': devices[p['device']]['trial'] = p['core']    # a core the others don't have
        elif event == 'trial over':
            devices[p['device']].pop('trial', None)
            for name in p['again']: on({**p, 'test': name}).update(result='not run', checks=[])
        elif event == 'carried on':
            for d in devices.values(): d.pop('trial', None)
        elif event == 'done': result = p['result']
    tests = {name: test for name, test in tests.items() if test['devices']}
    # a device that ended on a trial core is shown, and not counted: see running/runner.py finish()
    each = [on_device for test in tests.values() for d, on_device in test['devices'].items() if not devices.get(d, {}).get('trial')]
    checks = [c['result'] for on_device in each for c in on_device['checks']]
    count = lambda what: sum(x['result'] == what for x in each)
    return {'format': FORMAT, 'app': name, 'result': result, 'began': began.isoformat(), 'ended': ended.isoformat(), 'seconds': round((ended - began).total_seconds()),
            'tests': {'all': len(each), 'passed': count('passed'), 'failed': count('failed'), 'stuck': count('stuck'), 'not_finished': count('not finished'), 'not_run': count('not run')},
            'checks': {'all': len(checks), 'passed': checks.count('PASS'), 'failed': checks.count('FAIL'), 'stuck': checks.count('STUCK')},
            'devices': list(devices.values()), 'results': list(tests.values()), 'trouble': trouble}


def write(out, name, kinds):
    """The reports asked for ('html', 'json'), in the folder reports; the files."""
    told = made_of(out, name)
    folder = Path(out, FOLDER)
    folder.mkdir(parents=True, exist_ok=True)
    made = []
    for kind in kinds:
        path = folder / f"{told['began'][:19].replace('T', ' ').replace(':', '-').replace(' ', '_')}.{kind}"
        disk.write(path, page(told) if kind == 'html' else json.dumps(told, indent=2, ensure_ascii=False))
        made.append(path)
    return made


# --- the page


def lasted(seconds):
    m, s = divmod(seconds, 60)
    h, m = divmod(m, 60)
    return f'{h} h {m} min' if h else f'{m} min {s} s' if m else f'{s} s'


def picture(path):
    """The picture inside the page, or a word where there is none any more."""
    try: data = base64.b64encode(Path(path).read_bytes()).decode()
    except OSError: return '<p class="quiet">No picture: the device gave none, or it was cleared away since.</p>'
    return f'<img alt="The screen as the check was made" title="Click to make it larger or smaller" onclick="this.classList.toggle(&quot;big&quot;)" src="data:image/png;base64,{data}">'


def kept_text(path):
    """What was written down beside the picture: the steps, the words on the screen, the app's log."""
    try: return cases.beside(path).read_text(encoding='utf8') if path else ''
    except OSError: return ''


def page(told):
    e = lambda x: html.escape(str(x))
    names = [d['name'] for d in told['devices'] if d['connected']]
    absent = ', '.join(d['name'] for d in told['devices'] if not d['connected'])
    absent = f'<p class="missing">Not connected, so not tested: {e(absent)}</p>' if absent else ''
    tests, checks = told['tests'], told['checks']
    badge = lambda result: f'<span class="b {result.replace(" ", "-")}">{SAYS[result][0]} {SAYS[result][1]}</span>'

    def cell(test, d):
        x = test['devices'].get(d)
        if not x: return '<td class="quiet">—</td>'
        more = [lasted(x['seconds'])] if x['seconds'] else []
        if x['tries'] > 1: more.append(f"{x['tries']} tries")
        return f'<td>{badge(x["result"])}<small>{e(", ".join(more))}</small></td>'
    grid = ''.join(f'<tr><th scope="row">{e(t["title"])}<small>{e(t["name"])}</small></th>{"".join(cell(t, d) for d in names)}</tr>' for t in told['results'])

    problems = ''
    for t in told['results']:
        for d, x in t['devices'].items():
            for c in x['checks']:
                if c['result'] == 'PASS': continue
                text = kept_text(c['picture'])
                problems += (f'<article><h3>{badge("failed" if c["result"] == "FAIL" else "stuck")} {e(c["check"])}</h3><p class="quiet">{e(t["title"])}, step {c["step"]}, on {e(d)}</p>'
                             f'<p>{e(c["why"])}</p>{picture(c["picture"])}' + (f'<details><summary>Steps, screen and log</summary><pre>{e(text)}</pre></details>' if text else '') + '</article>')
    trouble = ''.join(f'<tr><td>{e(x["at"])}</td><td>{e(x["device"])}</td><td>{e(x["what"])}</td><td>{e(x["done"])}</td></tr>' for x in told['trouble'])
    devices = ''.join(f'<tr><th scope="row">{e(d["name"])}</th><td>{e(d["android"] or "not known")}</td><td>{e(d["screen"])}</td><td>{e(d["app"])}</td>'
                      f'<td>{"got to the end" if d["finished"] else e(d["why"] or "did not get to the end")}{e(f" (on trial core {d['trial']}: not counted)") if d.get("trial") else ""}</td></tr>' for d in told['devices'])
    every = ''
    for t in told['results']:
        rows = ''.join(f'<tr><td>{e(d)}</td><td>{c["step"]}</td><td>{e(c["check"])}</td><td>{badge({"PASS": "passed", "FAIL": "failed"}.get(c["result"], "stuck"))}</td></tr>'
                       for d, x in t['devices'].items() for c in x['checks'])
        if rows: every += f'<details><summary>{e(t["title"])}</summary><div class="wide"><table><tr><th>Device</th><th>Step</th><th>Check</th><th>Result</th></tr>{rows}</table></div></details>'
    part = lambda title, body: f'<section><h2>{title}</h2>{body}</section>' if body else ''
    table = lambda heads, rows: rows and '<div class="wide"><table><tr>' + ''.join(f'<th>{h}</th>' for h in heads) + f'</tr>{rows}</table></div>'
    others = [f'{tests[k]} {words}' for k, words in (('failed', 'failed'), ('stuck', 'stuck'), ('not_finished', 'not finished'), ('not_run', 'not run')) if tests[k]]
    began = time.strftime('%d %B %Y, %H:%M', time.strptime(told['began'][:19], '%Y-%m-%dT%H:%M:%S')).lstrip('0')
    return f'''<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>{e(told['app'])}: {e(WORDS[told['result']])}, {began}</title><style>{STYLE}</style></head><body>
<header class="{told['result'].lower().replace(' ', '-')}"><p>{e(told['app'])} on {len(names)} device{'s' * (len(names) != 1)}, {began}</p><h1>{e(WORDS[told['result']])}</h1>
<p>{tests['passed']} of {tests['all']} tests passed{''.join(', ' + x for x in others)}. {checks['all']} checks in {lasted(told['seconds'])}. A test counts once for each device.</p>{absent}</header>
{part('What did not pass', problems)}
{part('Tests and devices', table(['Test', *map(e, names)], grid))}
{part('Trouble with the devices', trouble and '<p class="quiet">What the tool saw to itself. It says nothing about the app.</p>' + table(['At', 'Device', 'What was wrong', 'What was done'], trouble))}
{part('Devices', table(['Device', 'Android', 'Screen', 'App', 'This run'], devices))}
{part('Every check', every)}
<footer>Passed: seen on the device. Failed: the app did wrong. Stuck: the test could not get on, which says nothing about the app.</footer>
</body></html>
'''


STYLE = '''
:root{color-scheme:light dark;--bg:#f7f8f6;--card:#fff;--text:#1d2420;--quiet:#5c6860;--line:#dde3dd;--good:#23683f;--goodbg:#dff0e4;--bad:#a3241c;--badbg:#fbe3e0;--warn:#7d4d00;--warnbg:#fbecd0}
@media(prefers-color-scheme:dark){:root{--bg:#141815;--card:#1d231f;--text:#e6ece7;--quiet:#a0ada4;--line:#333c36;--good:#93d8ab;--goodbg:#1c3a27;--bad:#ffb0a8;--badbg:#4a1f1b;--warn:#f2c477;--warnbg:#44320f}}
*{box-sizing:border-box}body{margin:0 auto;padding:32px 24px 64px;max-width:1200px;background:var(--bg);color:var(--text);font:16px/1.5 system-ui,sans-serif}
header{border-left:6px solid var(--warn);padding:4px 0 4px 20px}header.passed{border-color:var(--good)}header.failed{border-color:var(--bad)}header p{margin:0;color:var(--quiet)}header p.missing{color:var(--warn);font-weight:600}
h1{margin:4px 0 8px;font-size:32px;line-height:1.2}h2{margin:40px 0 12px;font-size:21px}h3{margin:0;font-size:17px}small{display:block;color:var(--quiet);font-size:13px;font-weight:400}.quiet,footer{color:var(--quiet)}
.wide{overflow-x:auto;background:var(--card);border:1px solid var(--line);border-radius:10px}table{border-collapse:collapse;width:100%}th,td{text-align:left;vertical-align:top;padding:10px 14px;border-top:1px solid var(--line)}tr:first-child>*{border-top:0}th{font-weight:600}
.b{display:inline-block;padding:1px 9px;border-radius:99px;font-size:14px;font-weight:600;white-space:nowrap;background:var(--warnbg);color:var(--warn)}.b.passed{background:var(--goodbg);color:var(--good)}.b.failed{background:var(--badbg);color:var(--bad)}.b.not-run,.b.not-finished{background:none;color:var(--quiet)}
article{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:18px 20px;margin-bottom:14px;overflow-wrap:anywhere}article p{margin:8px 0}img{display:block;max-width:100%;max-height:440px;border:1px solid var(--line);border-radius:6px;margin:12px 0;cursor:zoom-in}img.big{max-height:none;cursor:zoom-out}
details{margin:8px 0}summary{cursor:pointer;padding:4px 0;font-weight:600}pre{overflow:auto;max-height:420px;padding:12px;background:var(--bg);border-radius:6px;font-size:13px}footer{margin-top:40px;font-size:14px}
'''
