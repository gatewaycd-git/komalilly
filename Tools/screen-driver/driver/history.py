# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What came of each check in all runs so far (history.jsonl in the output folder), and from it a first guess at why one
doesn't pass now: what changed since it last did. A guess only: it says where to look first."""
import hashlib
import json
import statistics
import time
from pathlib import Path

from driver.remedies import GOT_ON

FILE = 'history.jsonl'
MOST = 20000    # lines kept


def rows(out):
    """The checks so far, the oldest first."""
    try: lines = Path(out, FILE).read_text(encoding='utf8').splitlines()
    except OSError: return []
    found = []
    for line in lines:
        try: found.append(json.loads(line))
        except ValueError: continue    # half written as a run was cut off
    return found


def mark_of(files):
    """Tells one state of these files from another."""
    whole = hashlib.sha1()
    for file in files:
        try: whole.update(file.read_bytes())
        except OSError: continue    # being saved just now
    return whole.hexdigest()[:10]


def usual(out, test):
    """The seconds each step of this test mostly takes, {'4. read': 6}: what a step is measured by while it is going on."""
    took = [r['took'] for r in rows(out) if r.get('took') and r['test'] == test][-30:]
    each = {step: [t[step] for t in took if step in t] for step in {step for t in took for step in t}}
    return {step: statistics.median(secs) for step, secs in each.items() if len(secs) >= 3}


class History:
    """Writes down each check of a run."""

    def __init__(self, out, project):
        self.path, self.project, self.marks = Path(out, FILE), Path(project), {}
        old = rows(out)
        if len(old) > MOST: self.path.write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in old[-MOST // 2:]), encoding='utf8')

    def take(self, point, took=None):
        """Keeps it. took: the seconds of each step, at a test's end. Gives what went unusually slow, in words."""
        name = (point.get('test') or '').split(' (')[0]
        if point.get('event') == 'begins': self.marks[point['device']] = self.mark(name)
        if point.get('event') == 'ends' and point['result'] == 'passed': check, result = GOT_ON, 'PASS'
        elif 'event' not in point: check, result = point['check'], point['result']
        else: return []
        test, tool = self.marks.get(point['device']) or self.mark(name)
        row = {'on': time.strftime('%Y-%m-%d %H:%M'), 'test': point['test'], 'check': check, 'device': point['device'], 'result': result,
               'app': point.get('app', ''), 'mark': test, 'tool': tool}
        slow = []
        if check == GOT_ON:
            row['took'] = took or {}
            slow = slower(rows(self.path.parent), row)
        try:
            with open(self.path, 'a', encoding='utf8') as f: f.write(json.dumps(row, ensure_ascii=False) + '\n')
        except OSError as e: print(f'the history was not kept: {e}')    # the run matters more
        return slow

    def mark(self, name):
        tests = self.project / 'tests'
        shared = [*Path(__file__).parent.glob('*.py'), *self.project.glob('*.py'), *self.project.glob('*.yaml'), *tests.glob('parts/*.yaml')]
        return mark_of(tests.rglob(f'{name}.yaml')), mark_of(sorted(shared))


def slower(before, row):
    """The steps of a test that took three times as long as they mostly do, and 20 seconds more at least."""
    same = [r['took'] for r in before if r.get('took') and (r['test'], r['mark']) == (row['test'], row['mark'])]
    found = []
    for step, secs in row['took'].items():
        others = [t[step] for t in same if step in t]
        usual = statistics.median(others) if len(others) >= 3 else None
        if usual is not None and secs > max(3 * usual, usual + 20): found.append(f"slow on {row['device']}: {row['test']} step {step} took {secs} s, mostly {usual:.0f} s")
    return found


def app_of(row):
    """The app's build where it is known, or its version and when it was installed."""
    return row['app'].partition(' build ')[2] or row['app']


def guess(out, test, check, device):
    """Where to look first, in a line, or '' when there is nothing to go by."""
    of_check = [r for r in rows(out) if (r['test'], r['check']) == (test, check)]
    here = [r for r in of_check if r['device'] == device]
    if not here or here[-1]['result'] == 'PASS': return ''
    now = here[-1]
    same = lambda r: (app_of(r), r['mark'], r['tool']) == (app_of(now), now['mark'], now['tool'])
    passed = [r for r in here if r['result'] == 'PASS']
    elsewhere = sorted({r['device'] for r in of_check if r['result'] == 'PASS' and r['device'] != device and same(r)})
    if any(same(r) for r in passed):
        tries = [r['result'] for r in here if same(r)]
        return f"comes and goes: the same app and test passed {tries.count('PASS')} of {len(tries)} times on {device}: timing, or what an earlier test left"
    if passed:
        last = passed[-1]
        changed = ['the app'] if app_of(last) != app_of(now) else []
        changed += [what for k, what in (('mark', 'this test'), ('tool', 'the steps or the tool')) if last[k] != now[k]]
        return f"passed on {device} on {last['on']}; changed since: {' and '.join(changed)}" + (f"; passes as it is now on {', '.join(elsewhere)}" if elsewhere else '')
    if elsewhere: return f"only {device}: the same app and test pass on {', '.join(elsewhere)}: its size, its Android version or its state"
    if not any(r['result'] == 'PASS' for r in of_check): return 'never passed on any device yet: look at the test first'
    return f'never passed on {device}; on others it did, with another app or test'
