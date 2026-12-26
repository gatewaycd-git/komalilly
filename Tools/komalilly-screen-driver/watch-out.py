# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Shows a run while it goes, for people: python watch-out.py. Start it before, during or after the run, in a window of
its own; it goes on with the next run too. It reads the folder out beside this file, where run.py writes, and needs no
packages. The keys are at the bottom of the screen; --plain writes lines instead, for a log or a small window.
It only looks: nothing on disk is written or changed by it, so it can never get in a run's way."""
import argparse
import json
import os
import re
import shutil
import sys
import textwrap
import time
import unicodedata
import webbrowser
from pathlib import Path

sys.dont_write_bytecode = True    # not even Python's own copies of what it imports, beside the driver's files
from driver import eye_monster, party    # noqa: E402
from running import remedies    # noqa: E402

HERE = Path(__file__).resolve().parent
OFF = '\033[0m'
COLOURS = {'green': '\033[32m', 'red': '\033[31m', 'yellow': '\033[33m', 'orange': '\033[38;5;208m', 'grey': '\033[90m', 'bold': '\033[1m',
           'blue': '\033[36m',
           'again': '\033[38;5;66m',    # still to come, as what is grey, with a little of the blue: passed, and done once more
           'chosen': '\033[30;46m', 'heads': '\033[30;42m'}
# for the devices' names where their logs run together; not those that mean something: red, orange, yellow, green
OWN = ('own 1', 'own 2', 'own 3', 'own 4', 'own 5', 'own 6')
COLOURS |= dict(zip(OWN, (f'\033[38;5;{n}m' for n in (75, 176, 80, 180, 141, 109))))
MARKS = {'PASS': ('green', '✓'), 'FAIL': ('red', '✗'), 'STUCK': ('orange', '?'),
         # what the run itself says, beside the checks (see Run.say): the driver's trouble, what is worth knowing, news
         'ERROR': ('red', '!'), 'WARN': ('yellow', '!'), 'NOTE': ('grey', '·')}
MEANS = {'PASS': 'As it should be.', 'FAIL': 'The app did wrong: ', 'STUCK': "The test couldn't get on: ",
         'ERROR': 'The driver had trouble: ', 'WARN': 'Worth knowing: ', 'NOTE': ''}
ENDS = {'PASSED': ('green', 'everything passed'), 'FAILED': ('red', 'something failed'), 'STUCK': ('orange', "didn't get to the end")}
ANSI = re.compile(r'\033\[[0-9;]*m')

# other looks, on a key: the colours that the computer had, and no others
INK = '\033[0;38;2;'
def ink(colour, paper='000000'): return INK + '%d;%d;%d;48;2;%d;%d;%dm' % tuple(bytes.fromhex(colour + paper))


def look(plain, paper='000000', **colours):
    """What each of COLOURS becomes: a colour on that paper, or a code from ink."""
    code = lambda c: c if c.startswith('\033') else ink(c, paper)
    return {OFF: ink(plain, paper), **{COLOURS[name.replace('_', ' ')]: code(c) for name, c in colours.items()}}


CYAN, MAGENTA, WHITE = '55ffff', 'ff55ff', 'ffffff'
GREEN, RED, BROWN = '00aa00', 'aa0000', 'aa5500'    # CGA's palette 0
EGA, STONE = '0000aa', '2c2824'
LOOKS = {
    # a PC of 1981 with a CGA card: black, cyan, magenta and white
    'cga': look(WHITE, green=ink(CYAN), grey=ink(CYAN), red=ink(MAGENTA), orange=ink(WHITE), yellow=ink(WHITE), blue=ink(WHITE), again=ink(CYAN), bold=ink(WHITE),
                chosen=ink('000000', CYAN), heads=ink('000000', MAGENTA),
                own_1=ink(CYAN), own_2=ink(MAGENTA), own_3=ink(WHITE), own_4=ink(CYAN), own_5=ink(MAGENTA), own_6=ink(WHITE)),
    # the same card's other palette: green, red and brown, the one nobody chose
    'cga2': look(BROWN, green=ink(GREEN), grey=ink(GREEN), red=ink(RED), orange=ink(BROWN), yellow=ink(BROWN), blue=ink(GREEN), again=ink(GREEN), bold=ink(BROWN),
                 chosen=ink('000000', GREEN), heads=ink('000000', RED),
                 own_1=ink(GREEN), own_2=ink(RED), own_3=ink(BROWN), own_4=ink(GREEN), own_5=ink(RED), own_6=ink(BROWN)),
    # the BIOS of a PC-98: eight colours, each of red, green and blue on or off, and what is chosen the other way round
    'pc98': look('ffffff', green=ink('00ff00'), grey=ink('00ffff'), red=ink('ff0000'), orange=ink('ff00ff'), yellow=ink('ffff00'), blue=ink('00ffff'),
                 again=ink('00ffff'), bold=ink('ffff00'), chosen=ink('000000', 'ffffff'), heads=ink('ffffff', '0000ff'),
                 own_1=ink('00ffff'), own_2=ink('ffff00'), own_3=ink('00ff00'), own_4=ink('ff00ff'), own_5=ink('ffffff'), own_6=ink('00ffff')),
    # a PC of 1984 with an EGA card: its sixteen colours, on blue
    'ega': look('ffffff', EGA, green='55ff55', grey='aaaaaa', red='ff5555', orange='ff55ff', yellow='ffff55', blue='55ffff', again='00aaaa', bold='ffff55',
                chosen=ink('000000', '00aaaa'), heads=ink('ffff55', 'aa0000'),
                own_1='55ffff', own_2='ffff55', own_3='55ff55', own_4='ff55ff', own_5='ffffff', own_6='aaaaaa'),
    # the dungeon of the Eye Monster: a wall of stone, torchlight and old gold
    'eye_monster': look('e8dcc0', STONE, green='6cc04c', grey='a0988c', red='f0543c', orange='f08c30', yellow='f8d048', blue='8cb4d8', again='94a4ac', bold='f0b848',
                        chosen=ink('201810', 'd8a040'), heads=ink('f8e8b0', '6c4424'),
                        own_1='8cb4d8', own_2='d8a040', own_3='9cc48c', own_4='d09080', own_5='e8dcc0', own_6='b8a0c8')}
JOKES = {'cga': 'Palette 1 of 2. The other one is worse.', 'cga2': 'Palette 2 of 2. The other one is better.', 'pc98': 'MEMORY 640KB + 14336KB OK', 'ega': 'Insert disk 2 of 5 into drive A: and press any key',
         'eye_monster': "You can't rest here, there are monsters nearby!"}
# the bar with them: its colour, the text, Esc, the shadow, and what is around it
BARS = {'cga': (CYAN, '000000', '000000', '3c3c3c', '000000'), 'cga2': (GREEN, '000000', '000000', '3c3c3c', '000000'), 'pc98': ('ffffff', '000000', '0000ff', '2c2c54', '000000'),
        'ega': ('aaaaaa', '000000', 'aa0000', '000000', EGA), 'eye_monster': ('5c5046', 'e8dcc0', 'f0b848', '12100e', STONE)}
TODO_MOST = 8    # rows of the to-do list at most: a longer one scrolls, and leaves the tests their room
PARTY_HIGH = party.HIGH + 3    # with its border and the names
LOOK_KEYS = {'a': 'cga', 'P': 'pc98', 'e': 'ega'}    # and i, seven times: the Eye Monster; W in cga: its other palette


def paint(text, colour): return f'{COLOURS[colour]}{text}{OFF}' if colour else text
def places(c):
    """How many a character takes: two for a Japanese one, none for an accent of its own."""
    return 0 if unicodedata.combining(c) or c in '\u200b\u200d\ufe0f' else 2 if unicodedata.east_asian_width(c) in 'WF' else 1


def length(text):
    text = ANSI.sub('', text)
    return len(text) if text.isascii() else sum(map(places, text))


def wrap(text, wide):
    """As textwrap, by the places that text takes."""
    return [x.replace('\0', '') for x in textwrap.wrap(''.join(c + '\0' * (places(c) - 1) for c in text.replace('\0', '')), max(2, wide))]


def in_blocks(row, over=None):
    """(the colour of the upper block, of the lower one) for each character, as text. over: {column: a character} written
    over it, in red: the -1s of a fight, which are damage."""
    over = over or {}
    return ''.join(ink('ff4030', lower or upper or STONE) + over[i] if i in over else ink(upper or STONE, lower or STONE) + '▀' if upper or lower
                   else OFF + ' ' for i, (upper, lower) in enumerate(row)) + OFF


def in_look(row, colours): return colours[OFF] + ANSI.sub(lambda m: colours.get(m[0], m[0] if m[0].startswith(INK) else colours[OFF]), row)


def fit(text, wide):
    """text cut or filled up to exactly wide places, its colours kept."""
    text = re.sub(r'[\x00-\x1a\x1c-\x1f\x7f]', ' ', text)    # a tab or a line's end would move the rest
    if length(text) <= wide: return text + ' ' * (wide - length(text))
    if wide < 1: return ''
    out, n = '', 0
    for part in re.split(f'({ANSI.pattern})', text):
        if ANSI.fullmatch(part): out += part; continue
        for c in part:
            if n + places(c) > wide - 1: n = wide; break    # nothing more, also not a narrower one
            out += c
            n += places(c)
    out += ' ' * (wide - 1 - length(out))
    return out + '…' + OFF


def box(title, rows, wide, high, right='', more=None):
    """rows in a border, with a title on its top line. more: for one that scrolls, whether there is more (above, below) what it
    shows: an arrow at the right end of the top and of the bottom line, solid if there is, an outline if not."""
    title, right = f' {title} ', f' {right} ' if right else ''
    line = '─' * max(0, wide - 4 - length(title) - length(right))
    edge = lambda t: paint(t, 'grey')
    up, down = (edge('─'), edge('─')) if more is None else (paint(s, 'bold') if there else edge(o) for there, s, o in zip(more, '▲▼', '△▽'))
    rows = (list(rows) + [''] * high)[:high - 2]
    return [edge('╭─') + paint(title, 'bold') + edge(line) + right + up + edge('╮'),
            *(edge('│') + ' ' + fit(r, wide - 4) + ' ' + edge('│') for r in rows), edge('╰' + '─' * (wide - 3)) + down + edge('╯')]


def lasted(secs):
    secs = int(secs)
    if secs >= 3600: return f'{secs // 3600} h {secs % 3600 // 60} min'
    return f'{secs // 60} min {secs % 60} s' if secs >= 60 else f'{secs} s'


def clock(secs):
    """The same for a narrow column: 5, 1:05, 1:02:05."""
    hours, mins, secs = int(secs) // 3600, int(secs) % 3600 // 60, int(secs) % 60
    return f'{hours}:{mins:02}:{secs:02}' if hours else f'{mins}:{secs:02}' if mins else str(secs)


def percent(share):
    """100% only when nothing is left: 73 of 74 and most of the last one is 99%."""
    return f'{int(share * 100 + 1e-6)}%'


class Run:
    """What is known of the run, from points.jsonl and the devices' logs."""

    def __init__(self, out):
        self.out, self.path = Path(out), Path(out, 'points.jsonl')
        self.at, self.rest, self.number = 0, b'', 0
        self.todo = []    # see remedies.py
        self.before = None    # the run before this one: (its tests, its result), when this saw it
        self.forget()

    def forget(self):
        self.its = {}
        self.devices, self.tests, self.checks, self.about, self.ends, self.steps = [], {}, [], {}, {}, {}
        self.began = self.ended = self.result = None
        self.tells = True    # whether the run says itself what has to pass again; one begun with an older version doesn't
        self.second = False    # whether such a run checks everything again, with another app
        self.owed = {}    # device: {test: how many times it has to pass again}
        self.core = ''    # the driver's code the run is in now (run.py --core changes it)
        self.trials = {}    # device: the core it tries, which the others don't have (run.py --core -d)
        self.switch = None    # while one core hands the run over to another: the "core" line that said so
        self.trouble = ''    # why the newest driver code isn't the one the run is in, when it was refused or failed
        self.open = {}    # (test, device): what didn't pass the last time it was done, until it passes
        self.round = {}    # the same of the time it is being done now
        self.paused = []    # devices that rest after the test they are in
        self.notes = []    # devices that hung and were started again

    def read(self):
        """Takes in what is new; whether there was anything."""
        self.todo = remedies.read(self.out)
        try:
            size = self.path.stat().st_size if self.path.exists() else 0
            if size < self.at: self.at, self.rest = 0, b''    # a new run began the file anew
            if size == self.at: return False
            with open(self.path, 'rb') as f: f.seek(self.at); new = f.read()
        except OSError: return False    # in use just now: the next look goes on from the same place
        self.rest += new
        self.at += len(new)
        *whole, self.rest = self.rest.split(b'\n')    # the last line may be half written
        for line in whole:
            try: self.take(json.loads(line))
            except (ValueError, KeyError, TypeError): continue    # damaged, or another version's: the rest is still good
        return True

    def items(self):
        """The to-do list. elsewhere: still open from a run before, in a test that this one doesn't do."""
        return [{**x, 'elsewhere': bool(self.began and x['open'] and x['test'] not in self.tests)} for x in self.with_owed()]

    def with_owed(self):
        """The list with what an older run doesn't write in it: what has to pass again."""
        if not self.second: return [{**x, 'over': True} for x in self.todo] if self.result else self.todo
        # a check that passed in a test that did not has to pass again with it
        of = lambda test, d: self.owed.get(d, {}).get(test) or bool(self.open.get((test, d))) * 1
        left = lambda x: {d: n for d in x['open'] + x['done'] if (n := of(x['test'], d))}
        return [{**x, 'again': 1, 'owed': left(x)} for x in self.todo]

    def say(self, line, kind, what, why='', device='', about='run'):
        """Something the run itself says: in the checks list beside the checks (² and ³), and newest in the summary.
        kind: ERROR, WARN or NOTE. what: the line in the list; why: the rest, in the check window."""
        self.notes.append(f"{line['at']} {what}" + (f': {why}' if why else ''))
        self.checks.append({'at': line['at'], 'device': device or line.get('device') or 'run', 'test': about, 'check': what, 'why': why,
                            'result': kind, 'said': True, 'picture': None, 'step': '', 'android': '', 'screen': ''})

    def count_again(self, at, passed):
        """The same as run.py's Worker.count(), for a run that doesn't tell it."""
        (test, device), mine = at, self.owed.setdefault(at[1], {})
        was_owed = mine.pop(test, None)
        if passed and not was_owed and self.open.get(at): mine[test] = 1

    def take(self, line):
        if line.get('event') == 'started':
            if self.began: self.before = list(self.tests), self.result
            self.forget()
            self.number += 1
            self.began, self.devices, self.tests = line['at'], list(line['devices']), line['tests']
            self.its = line.get('of') or {}
            self.tells = line.get('owes', False)
            self.core = line.get('core', '')
        elif line.get('event') == 'done':
            self.ended, self.result = line['at'], line['result']
            if self.result == 'PASSED':    # what a device never did was left out there on purpose: it isn't waited for
                self.its = {d: [t for t in self.of(d) if (t, d) in self.ends] for d in self.devices}
            if self.second: self.second, self.owed = False, {}    # only worked out here: the run was not going to do it
        elif line.get('event') == 'begins':
            self.ends[line['test'], line['device']] = 'running'
            self.steps[line['test']] = line['steps']
            self.round[line['test'], line['device']] = []
            self.about[line['device']] = line
        elif line.get('event') == 'again':
            self.say(line, 'ERROR' if line['gave_up'] else 'WARN', 'given up on' if line['gave_up'] else 'started again', line['why'])
        elif line.get('event') == 'joined':
            if line['device'] not in self.devices: self.devices.append(line['device'])
            self.its.setdefault(line['device'], [])
            self.say(line, 'NOTE', 'joined the run')
        elif line.get('event') == 'of':
            self.its = line['of']
            # those taken out again before any device began them
            there = {t for tests in self.its.values() for t in tests} | {t for t, _ in self.ends}
            self.tests = {t: title for t, title in self.tests.items() if t in there}
        elif line.get('event') == 'owes': self.owed[line['device']] = line['tests']
        elif line.get('event') in ('left', 'rests'): pass
        elif line.get('event') == 'paused': self.paused = line['devices']
        elif line.get('event') == 'module': self.say(line, 'WARN', 'a module', line['why'], about='module')
        elif line.get('event') == 'asks': self.say(line, 'ERROR', 'somebody has to answer the device', line['why'], about='device')
        elif line.get('event') == 'moved': self.say(line, 'NOTE', 'found again under another name', f"{line['was']} is {line['serial']} now: adb named it anew", about='device')
        elif line.get('event') == 'slow': self.say(line, 'NOTE', 'slower than usual', line['why'], about=line.get('test') or 'run')
        # run.py --core: "core" when the run hands over, then "carried on" from the core that took it, or "core failed"
        # (from the launcher) when the new one couldn't, and the run goes back to the one it had
        elif line.get('event') == 'core':
            self.switch = line
            if line.get('now'):
                cut = ', '.join(f'{t} on {d}' for d, t in (line.get('cut') or {}).items())
                how = 'every device was stopped where it was' + (f' ({cut} still to do)' if cut else '')
            else: how = 'each device ended the test it was in first'
            self.say(line, 'NOTE', f"new driver code {line['to']} asked for", f"{how}; handing over from {line['from']}", about='driver')
        elif line.get('event') == 'carried on':
            self.switch, self.core, self.trials = None, line['core'], {}
            if not line.get('back'): self.trouble = ''
            for d, tests in (line.get('again') or {}).items():
                for t in tests: self.ends.pop((t, d), None)    # cut off by the switch: to do again, not a result
            again = '; '.join(f"{', '.join(t)} on {d}" for d, t in (line.get('again') or {}).items())
            if line.get('back'): self.say(line, 'WARN', f"back on the driver code it had ({line['core']})", 'the new code could not go on with the run', about='driver')
            else: self.say(line, 'NOTE', f"driver code {line['core']} has taken over", (f'done again: {again}' if again else 'nothing to do again'), about='driver')
        elif line.get('event') == 'trial':    # a core on some devices first; each trouble counted as it goes
            self.trials[line['device']] = line['core']
            count = f"trouble in {line['trouble']}" + (f" of {line['of']}" if line.get('of') else '')
            if line['trouble']: self.say(line, 'WARN', f"trial core {line['core']}, {count}", f"{line['in']}: {line['why']}", about='driver')
            else: self.say(line, 'NOTE', f"on trial core {line['core']}", 'from its next test on; it counts apart from the others' + (f", and falls back after trouble in {line['of']} tests" if line.get('of') else ''), about='driver')
        elif line.get('event') == 'trial over':
            self.trials.pop(line['device'], None)
            for t in line.get('again') or []: self.ends.pop((t, line['device']), None)    # done again in the others' core
            self.say(line, 'WARN' if line['how'] == 'fell back' else 'NOTE', f"trial core {line['core']} {line['how']}",
                     '; '.join(x for x in (f"after {line['why']}" if line.get('why') else '', f"done again: {', '.join(line['again'])}" if line.get('again') else '') if x), about='driver')
        elif line.get('event') == 'running':    # the run's own packages were changed (running/): taken, or why not
            if line['why']: self.say(line, 'WARN', "the run's own packages were not taken", line['why'], about='running')
            else: self.say(line, 'NOTE', "the run's own packages were changed", f"set {line['set']} from now on", about='running')
        elif line.get('event') == 'swap settled': self.say(line, 'NOTE', 'the core swap has settled', line['why'], about='driver')
        elif line.get('event') == 'core refused':    # run.py --core tried it and it could not run: the run never had it
            self.trouble = 'new driver code refused'
            self.say(line, 'ERROR', 'new driver code refused', f"{line['why']}. The run goes on as it was", about='driver')
        elif line.get('event') == 'core failed':
            self.switch = None
            self.trouble = 'new driver code failed' + ('' if line.get('back_to') else ', run stopped')
            back = f"going back to {line['back_to']}" if line.get('back_to') else 'the run stops here (--resume goes on with it)'
            self.say(line, 'ERROR', f"new driver code {line['to']} failed", f"{line['why']}; {back}", about='driver')
        elif line.get('event') == 'outdated':    # they passed with the app before this one
            for at, how in self.ends.items():
                if how != 'passed': continue
                self.ends[at] = 'outdated'
                if not self.tells: self.owed.setdefault(at[1], {})[at[0]] = 1
            self.second = not self.tells
        elif line.get('event') == 'fixed':
            for new in line.get('add', []): self.tests.setdefault(new['name'], new['title'])
            if line.get('remove'): self.say(line, 'NOTE', 'taken out', ', '.join(line['remove']))
            elif line['tests']: self.say(line, 'NOTE', 'a fix came: done again', ', '.join(line['tests']))
            elif line.get('add'): self.say(line, 'NOTE', 'added', ', '.join(x['name'] for x in line['add']))
        elif line.get('event') == 'ends':
            at = line['test'], line['device']
            if self.second: self.count_again(at, line['result'] == 'passed')
            self.ends[at] = line['result']
            self.open[at] = [] if line['result'] == 'passed' else self.round.get(at, [])
        elif 'event' in line: pass    # a kind of line this viewer doesn't know yet: never a check. Keep this last
        else:
            if line['device'] not in self.devices: self.devices.append(line['device'])
            self.about[line['device']] = line
            self.checks.append(line)
            at = line['test'], line['device']
            if line['result'] != 'PASS':
                self.round.setdefault(at, []).append(line)
                self.open[at] = self.round[at]

    def running(self): return bool(self.began) and not self.result

    def silent(self):
        """For how many seconds nothing has been heard of the run; run.py says every other second that it is there."""
        try: return time.time() - Path(self.out, 'alive').stat().st_mtime if self.running() else 0
        except OSError: return 0

    def cut_off(self): return self.silent() > 20

    def secs(self):
        of = lambda t: sum(int(x) * y for x, y in zip(t.split(':'), (3600, 60, 1)))
        return (of(self.ended or time.strftime('%H:%M:%S')) - of(self.began)) % 86400 if self.began else 0

    def count(self, result, device=None):
        """The checks that passed; or those that didn't and are still open: not those that passed after a fix, nor those
        of a test with a fix that is being tried (the to-do list has them as done again, not as open)."""
        them = self.checks if result == 'PASS' else [c for at, cs in self.open.items() if not self.fix_waits(*at) for c in cs]
        return sum(c['result'] == result and device in (None, c['device']) for c in them)

    def colour(self, device=None):
        """red: something failed and is still open; orange: only stuck tests are; green: nothing is."""
        return next((MARKS[r][0] for r in ('FAIL', 'STUCK') if self.count(r, device)), 'green')

    def of(self, device):
        """The tests this device has to do: not every device does them all."""
        return [t for t in self.tests if t in self.its.get(device, self.tests)]

    def stand(self, share):
        """The bar of the whole run: of all that is done (share), what passed, what failed and what is stuck."""
        every = [(t, d) for d in self.devices for t in self.of(d)]
        bad = {r: 0 for r in ('FAIL', 'STUCK')}
        through = 0    # the others wait to be done again
        for at in every:
            kinds = [] if self.fix_waits(*at) else [c['result'] for c in self.open.get(at, [])]
            for r in bad: bad[r] += kinds.count(r) / len(kinds) if kinds else 0    # a test can have some of both
            through += bool(kinds) and self.through(*at)
        of = lambda n: n / max(1, len(every))
        again = min(of(self.again_left(None)), max(0, share - of(through)))
        return (max(0, share - of(through) - again), 'green'), (again, 'again'), *((of(n), MARKS[r][0]) for r, n in bad.items())

    def tests_done(self, device):
        """How many of its tests this device is through with: passed, or failed with no fix that waits to be tried."""
        return sum(self.through(t, device) for t in self.of(device))

    def again(self, test, device):
        """How many times a test that passed has to pass again: a new app came since, or a fix. It stays counted as done
        meanwhile, so that a run that was nearly through doesn't look as if it had lost everything."""
        passed = self.ends.get((test, device)) in ('passed', 'running', 'outdated') and not self.open.get((test, device))
        return self.owed.get(device, {}).get(test, 0) if passed else 0

    def again_left(self, device):
        """How many tests that is, on a device or (None) on all of them."""
        return sum(self.again(t, d) > 0 for d in ([device] if device else self.devices) for t in self.of(d))

    def through(self, test, device):
        how = self.ends.get((test, device))
        if self.again(test, device): return True    # it passed; what is left of it is counted by itself
        return how not in (None, 'running', 'outdated') and not self.fix_waits(test, device)

    def fix_waits(self, test, device):
        """A fix came for what didn't pass of this test on this device, and is being tried or waits its turn."""
        return any(x['test'] == test and device in x['open'] and device in x.get('fixed', []) for x in self.todo)

    def log(self, device):
        try: return Path(self.out, device, 'log.txt').read_text(encoding='utf8', errors='replace').splitlines()
        except OSError: return []

    def all_logs(self):
        """The newest lines of every device's log, [(device, line)], in the order they were written."""
        of = lambda t: sum(int(x) * y for x, y in zip(t.split(':'), (3600, 60, 1)))
        began, found = of(self.began) if self.began else 0, []
        for device in self.devices:
            when = 0    # a line without a time of its own belongs to the one before it
            for line in self.log(device)[-400:]:
                if re.match(r'\d\d:\d\d:\d\d ', line): when = (of(line[:8]) - began) % 86400    # also past midnight
                found.append((when, device, line))
        return [(device, line) for _, device, line in sorted(found, key=lambda x: x[0])]

    def doing(self, device):
        """(the test it is in, what it does now, for how many seconds, how much of all its tests is done: 0 to 1)."""
        mine = {t: self.ends.get((t, device)) for t in self.of(device)}
        ended = self.tests_done(device)
        test = next((t for t, how in mine.items() if how == 'running'), '')
        counted = test and self.through(test, device)    # done again: the bar has it already
        part = lambda step: (ended + (0 if counted else min(1, step / max(1, self.steps.get(test, 1))))) / max(1, len(mine))
        if not self.running(): return '', '', None, part(0)
        if not test: return '', 'finished' if ended == len(mine) and not self.again_left(device) else 'paused' if device in self.paused else 'waiting for its turn' if ended else 'starting', None, part(0)
        step = next((m for m in (re.match(r'(\d\d:\d\d:\d\d) (\d+)\. (.*)', x) for x in reversed(self.log(device))) if m), None)
        if not step: return test, 'starting', None, part(0)
        of = lambda t: sum(int(x) * y for x, y in zip(t.split(':'), (3600, 60, 1)))
        return test, (f'trial core {self.trials[device]} · ' if device in self.trials else '') + ('pauses after this · ' if device in self.paused else '') + step[3], (of(time.strftime('%H:%M:%S')) - of(step[1])) % 86400, part(int(step[2]) - 1)

    def state(self, test, device):
        """How a test stands on a device, in a mark."""
        mine = [c for c in self.checks if (c['test'], c['device']) == (test, device)]
        how = self.ends.get((test, device))
        if test not in self.of(device): return paint('· no run', 'grey')    # it doesn't have what the test needs
        if how == 'running' and self.running(): return paint('… running', 'blue')
        if left := self.again(test, device): return paint('✓', 'green') + paint(' ↻ again' + (f' {left}x' if left > 1 else ''), 'again')
        if how == 'passed': return paint('✓ fixed' if any(c['result'] != 'PASS' for c in mine) else '✓ passed', 'green')
        if how == 'outdated': return paint('↻ recheck', 'again')
        for r in ('FAIL', 'STUCK'):
            if any(c['result'] == r for c in mine): return paint(MARKS[r][1] + ' ' + r.lower(), MARKS[r][0])
        if how: return paint('– stopped', 'grey')    # cut off before its end: that says nothing
        if self.running() and device in self.paused: return paint('‖ paused', 'yellow')
        if not self.running(): return paint('· no run', 'grey')
        waits = self.queue(device)
        place = waits.index(test) + 1 if test in waits else 0
        nth = 'th' if place % 100 in (11, 12, 13) else {1: 'st', 2: 'nd', 3: 'rd'}.get(place % 10, 'th')
        return paint('· next' if place == 1 else f'· {place}{nth}' if place else '· waiting', 'grey')

    def queue(self, device):
        """What this device has still to begin, in the order it does it; the rows are in another device's. What failed on
        two devices and waits for a fix comes last."""
        order = [t for t in self.its.get(device, self.tests) if t in self.tests]
        try: late = json.loads(Path(self.out, 'later.json').read_text(encoding='utf8'))
        except (OSError, ValueError): late = []    # none, or being written just now
        return sorted((t for t in order if (t, device) not in self.ends), key=lambda t: t in late)


def meter(share, wide, *parts, again=0):
    """[||||||      52%], as htop draws it. parts: (share, colour), from the left; a small one still gets a bar."""
    inner = max(4, wide - 2)
    said = percent(share) + (f' ↻ {again} left' if again and inner > 24 else f' ↻ {again}' if again else '')
    long = [max(round(part * inner), part > 0) for part, _ in parts]
    long[0] = max(0, min(long[0], inner - sum(long[1:])))    # the first makes room for the small ones
    bar = ('|' * sum(long)).ljust(inner)[:inner - len(said)] + said
    out, at = '', 0
    for n, (_, colour) in zip(long, parts):
        if n: out += paint(bar[at:at + n], colour)
        at += n
    return paint('[', 'bold') + out + paint(bar[at:], 'grey') + paint(']', 'bold')


HELP = [('1 2 3 4 5', 'show or hide a box: tests, checks, the chosen check, the log, what to do'), ('← →  h l', 'the device: one, or all of them; the log goes with it'),
        ('↑ ↓  k j', 'the check, or what Tab chose; the newest is followed again at the bottom'), ('PgUp PgDn', 'ten at a time'),
        ('Tab', '↑ ↓ go through the tests, then the to-do list (with why beside it), then the checks again'), ('g G  Home End', 'the first; the newest'), ('f', "only what didn't pass, or everything"), ('[ ]', 'the log, up and down'),
        ('o  Enter', "the chosen check's picture"), ('p  Space', 'hold the screen still; the run goes on'), ('? ', 'this help'), ('q  Esc', 'quit; the run goes on')]


class View:
    """The whole screen, and what the keys do to it: every key works at once, as in top."""
    BOXES = {'1': 'tests', '2': 'checks', '3': 'check', '4': 'log', '5': 'todo'}

    def __init__(self, run):
        self.run, self.boxes = run, set(self.BOXES.values())
        self.device = 0    # 0: all of them
        self.back = self.log_back = 0    # how far up from the newest
        self.only_bad = self.held = self.helping = False
        self.look = None    # one of LOOKS
        self.called = 0    # how many times i was pressed, with nothing between
        self.within = 'checks'    # the box the arrows go through: checks, tests or todo (Tab)
        self.item = self.test = 0    # where it is in the to-do list, and in the tests
        self.on = None    # the name of that test
        self.said, self.seen = '', 0
        self.fight = eye_monster.Fight()    # Space in the Eye Monster's look

    def follow(self):
        """The test that was chosen stays so when others come or go; when it went itself, the one in its place."""
        there = list(self.run.tests)
        self.test = there.index(self.on) if self.on in there else max(0, min(self.test, len(there) - 1))
        self.on = there[self.test] if there else None

    def names(self): return [None, *self.run.devices]
    def chosen(self): return self.names()[min(self.device, len(self.run.devices))]

    def listed(self):
        """The checks shown, the newest last."""
        return [c for c in self.run.checks if self.chosen() in (None, c['device'], 'run') and (not self.only_bad or c['result'] not in ('PASS', 'NOTE'))]

    def items(self):
        """The to-do list: what is open first. With a device chosen, what it has on it, as it stands there."""
        d = self.chosen()
        them = self.run.items()
        if d: them = [{**x, 'open': [y for y in x['open'] if y == d], 'done': [y for y in x['done'] if y == d],
                       'owed': {y: n for y, n in (x.get('owed') or {}).items() if y == d}, 'elsewhere': x['elsewhere'] and d in x['open']} for x in them if d in (*x['open'], *x['done'])]
        return sorted(them, key=lambda x: (not x['open'], x['elsewhere'], remedies.through(x)))

    def selected(self):
        if self.within == 'todo' and self.items():
            x = self.items()[min(self.item, len(self.items()) - 1)]
            last = [c for c in self.run.checks if (c['test'], c['check']) == (x['test'], x['check']) and c['result'] != 'PASS' and self.chosen() in (None, c['device'])]
            return last[-1] if last else {**x, 'device': ', '.join(x['open'] or x['done']), 'android': '?', 'screen': '', 'at': 'a run before'}
        rows = self.listed()
        return rows[max(0, len(rows) - 1 - self.back)] if rows else None

    def key(self, k):
        """Whether to go on."""
        self.said = ''
        self.called = self.called + 1 if k == 'i' else 0
        if self.called == 7: self.look, self.helping = 'eye_monster', False; return True
        if self.helping: self.helping = False; return k != 'q'
        steps = {'up': 1, 'k': 1, 'down': -1, 'j': -1, 'pageup': 10, 'pagedown': -10}
        if k == 'esc' and self.look: self.look = None; return True
        if k in ('q', 'esc'): return False
        if k in self.BOXES:
            self.boxes ^= {self.BOXES[k]}
            if self.within not in self.boxes: self.within = 'checks'
        elif k == 'tab':
            there = ['checks'] + ['tests'] * bool(self.run.tests) + ['todo'] * bool(self.run.todo)
            self.within = there[(there.index(self.within) + 1) % len(there)] if self.within in there else 'checks'
            self.boxes |= {self.within}
        elif self.within == 'tests' and k in (*steps, 'home', 'g', 'end', 'G'):
            last = len(self.run.tests) - 1
            on = -steps.get(k, 0)
            self.test = 0 if k in ('home', 'g') else last if k in ('end', 'G') else max(0, min(last, self.test + on))
            self.on = next(iter(list(self.run.tests)[max(0, self.test):]), None)    # all of them can have been taken out
        elif self.within == 'todo' and k in (*steps, 'home', 'g', 'end', 'G'):
            last = len(self.items()) - 1
            self.item = 0 if k in ('home', 'g') else last if k in ('end', 'G') else max(0, min(last, self.item - steps[k]))
        elif k in steps: self.back = max(0, min(len(self.listed()) - 1, self.back + steps[k]))
        elif k in ('home', 'g'): self.back = max(0, len(self.listed()) - 1)
        elif k in ('end', 'G'): self.back = self.log_back = 0
        elif k in ('left', 'h', 'right', 'l'):
            self.device = (self.device + (1 if k in ('right', 'l') else -1)) % len(self.names())
            self.back = self.log_back = 0
        elif k == '[': self.log_back += 5
        elif k == ']': self.log_back = max(0, self.log_back - 5)
        elif k == 'f': self.only_bad, self.back = not self.only_bad, 0
        elif k == ' ' and self.look == 'eye_monster': self.fight.hit()    # p still holds the screen
        elif k in ('p', ' '): self.held = not self.held
        elif k == '?': self.helping = True
        elif k == 'W' and self.look in ('cga', 'cga2'): self.look = 'cga2' if self.look == 'cga' else 'cga'    # the card's other palette
        elif k in LOOK_KEYS: self.look = None if self.look == LOOK_KEYS[k] else LOOK_KEYS[k]
        elif k in ('o', 'enter'): self.open()
        return True

    def open(self):
        c = self.selected()
        if not c or not c.get('picture') or not Path(c['picture']).exists(): self.said = 'there is no picture to open'; return
        webbrowser.open(Path(c['picture']).resolve().as_uri())
        self.said = 'opened the picture'

    # --- the screen
    def draw(self, wide, high):
        if wide < 70 or high < 18: return [fit('Make this window larger, or use --plain', wide)]
        if self.seen != self.run.number: self.seen, self.back, self.device = self.run.number, 0, 0
        self.follow()
        rows = self.summary(wide) + self.devices(wide, high // 2)
        if not self.run.todo and self.within == 'todo': self.within = 'checks'
        self.todo_high = min(len(self.run.todo), max(3, high // 3), TODO_MOST) + 2 if 'todo' in self.boxes and self.run.todo else 0
        beside = self.look == 'eye_monster' and not self.helping and wide >= 120 and self.boxes & {'tests', 'checks'} and self.boxes & {'check', 'log'}
        todo = self.box_todo(wide, self.todo_high) if self.todo_high and not beside else []
        foot = self.bar(wide) if self.look else self.foot(wide)
        left = high - len(rows) - len(todo) - len(foot)
        if left < 5: todo, left = [], left + len(todo)    # a low window
        if self.helping:
            rows += box('Keys', [f"{paint(f'{k:<16}', 'bold')}{w}" for k, w in HELP], wide, left, paint('any key closes this', 'grey'))
        elif left >= 5: rows += self.panes(wide, left)
        rows = (rows + todo)[:high - len(foot)]
        return rows + [' ' * wide] * (high - len(foot) - len(rows)) + foot

    def summary(self, wide):
        run = self.run
        if run.began is None: return box('komalilly-screen-driver', ['Waiting for a run to start.'], wide, 3, paint('no run', 'grey'))
        colour, state = ENDS[run.result] if run.result else ('blue', 'running')
        if run.paused and run.running():
            rest = [d for d in run.paused if not run.doing(d)[0]]
            if len(rest) == len(run.devices): colour, state = 'yellow', 'paused'
        if run.trouble and not run.result: colour, state = 'yellow', f'{state} · {run.trouble} (see the notes)'
        if run.switch and not run.result: colour, state = 'blue', 'switching driver code' + (', devices stopped' if run.switch.get('now') else '')
        if run.cut_off(): colour, state = 'red', f'cut off {lasted(run.silent())} ago'
        share = sum(run.doing(d)[3] for d in run.devices) / max(1, len(run.devices))
        counts = '  '.join(paint(f'{mark} {run.count(r)} {w}', c if run.count(r) else 'grey')
                           for (r, (c, mark)), w in zip(MARKS.items(), ('passed', 'failed', 'stuck')))
        done = sum(all(run.through(t, d) for d in run.devices if t in run.of(d)) for t in run.tests)
        now = [t for t in run.tests if 'running' in (run.ends.get((t, d)) for d in run.devices)]
        line = f"{paint(f'tests {done}/{len(run.tests)} done', 'bold')} on {len(run.devices)} device{'s' * (len(run.devices) != 1)}"
        if now: line += f" · now {paint(', '.join(now), 'blue')}"
        if left := run.again_left(None): line += paint(f' · ↻ {left} that passed are done once more, with what is new', 'again')
        if run.before:
            tests, result = run.before
            colour_before, said = ENDS.get(result, ('yellow', 'was cut off'))
            line += paint(f" · the run before ({', '.join(tests)}): ", 'grey') + paint(said, colour_before)
        if run.paused and run.running() and not run.cut_off(): line += ' · ' + paint(f"paused: {', '.join(run.paused)}; run.py --resume goes on", 'yellow')
        if run.cut_off(): line = paint('The run has ended before its time. ', 'red') + paint('python run.py --resume', 'bold') + ' goes on from here'
        elif run.notes: line += ' · ' + paint(run.notes[-1], 'yellow')
        bar = meter(share, max(20, wide - 4 - length(counts) - 2), *run.stand(share), again=run.again_left(None))    # the devices' own bars, taken together
        return box(f'komalilly-screen-driver · run of {run.began[:5]}', [line, bar + '  ' + counts], wide, 4,
                   paint(('held · ' if self.held else '') + (state if run.cut_off() else f'{state} · {lasted(run.secs())}'), colour))

    def devices(self, wide, most):
        run = self.run
        small = wide < 110
        rows = [paint(fit(f"{'DEVICE':<12}" + ('' if small else f"{'ANDROID':<9}{'SCREEN':<13}") + f"{'TESTS':<7}{'PROGRESS':<20}{'✓':>4}{'✗':>4}{'?':>4}{'TIME':>7}  {'TEST':<20} NOW", wide - 4), 'heads')]
        for i, name in enumerate(self.names()):
            if name is None:
                row = f"{'all':<12}" + ('' if small else ' ' * 22) + ' ' * 27
                test = now = since = ''
            else:
                a = run.about.get(name, {})
                test, now, since, share = run.doing(name)
                since = '' if since is None else clock(since)
                row = f'{name:<12}' + ('' if small else f"{a.get('android', ''):<9}{a.get('screen', ''):<13}") + f'{run.tests_done(name)}/{len(run.of(name))}'.ljust(7) + self.bar_of(name, share) + ' '
            for r in ('PASS', 'FAIL', 'STUCK'):    # the checks' own counts; what the run said is in the list
                colour, n = MARKS[r][0], run.count(r, name)
                row += paint(f'{n:>4}', colour if n else 'grey')
            row += f"{since:>7}  {paint(f'{test:<20}', 'blue')} {now}"
            rows.append(paint(fit(ANSI.sub('', row), wide - 4), 'chosen') if i == self.device else row)
        return box('devices', rows, wide, min(len(rows), max(4, most)) + 2, paint('← →', 'bold'))

    def bar_of(self, name, share):
        left, all_of_it = self.run.again_left(name), max(1, len(self.run.of(name)))
        again = min(share, left / all_of_it)
        return meter(share, 19, (share - again, self.run.colour(name)), (again, 'again'), again=left)

    def panes(self, wide, high):
        """The boxes that are on, in two columns where there is room."""
        left = [b for b in ('tests', 'checks') if b in self.boxes]
        right = [b for b in ('check', 'log') if b in self.boxes]
        if self.look == 'eye_monster':    # it and the party in the places of those two
            right = [{'check': 'eye_monster', 'log': 'party'}[b] for b in right]
            if len(right) == 2 and high < PARTY_HIGH + 9: right = ['eye_monster']
        if not left and not right: return [' ' * wide] * high
        if wide < 120 or not left or not right: return self.column(left + right, wide, high)
        half = wide * 11 // 20
        if 'party' in right: half = min(half, wide - 4 - party.WIDE * len(party.HEADS))    # nobody stays outside
        if self.look == 'eye_monster' and self.todo_high:    # what to do is under the checks, and leaves them some room
            under = min(self.todo_high, max(0, high - 5 * len(left)))
            under = under if under >= 3 else 0
            return [a + b for a, b in zip(self.column(left, half, high - under) + (self.box_todo(half, under) if under else []), self.column(right, wide - half, high))]
        return [a + b for a, b in zip(self.column(left, half, high), self.column(right, wide - half, high))]

    def column(self, names, wide, high):
        """Boxes above each other. Tests and the chosen check take what they need, the lists the rest."""
        need = {'tests': min(len(self.run.tests) + 3, max(6, high - 8)), 'check': 9, 'party': PARTY_HIGH}    # tests: smaller before it goes
        fixed = {n: need[n] for n in names if n in need}
        grows = [n for n in names if n not in need]
        while fixed and high - sum(fixed.values()) < 5 * len(grows): fixed.pop(next(iter(fixed))); names = [n for n in names if n in fixed or n in grows]
        rest = high - sum(fixed.values())
        if not grows: grows, rest = [names[-1]], rest + fixed.pop(names[-1])
        rows = []
        for n in names:
            size = fixed.get(n) or rest // len(grows) + (rest % len(grows) if n == grows[-1] else 0)
            rows += getattr(self, 'box_' + n)(wide, size)
        return rows

    def box_tests(self, wide, high):
        run = self.run
        devices = [self.chosen()] if self.chosen() else run.devices
        first_wide = min(34, max([len(t) for t in run.tests] + [4]) + 2)
        each = max(5, min(12, (wide - 4 - first_wide) // max(1, len(devices))))
        rows = [paint(fit(f"{'TEST':<{first_wide}}" + ''.join(fit(d.upper(), each - 1) + ' ' for d in devices), wide - 4), 'heads')]
        through = [t for t in run.tests if all(run.through(t, d) and not run.open.get((t, d)) for d in devices if t in run.of(d))]
        # what a device does now or still has to do again is not over yet, also when it passed before
        going = {t for t in run.tests if run.running() and any(run.ends.get((t, d)) == 'running' for d in devices)}
        over = [t for t in through if t not in going and not any(run.again(t, d) for d in devices)]
        shown, room, here = list(run.tests), high - 3, self.within == 'tests'
        self.test = max(0, min(self.test, len(shown) - 1))
        more = max(0, len(shown) - room)
        if more and here:
            first = max(0, min(self.test - room // 2, more))
            shown = shown[first:first + room]
        elif more:    # those that are over make room for the others, and those being done now stay longest
            hidden = over[:more]
            hidden += [t for t in reversed(shown) if t not in hidden and t not in going][:more - len(hidden)]
            hidden += [t for t in reversed(shown) if t not in hidden][:more - len(hidden)]
            shown = [t for t in shown if t not in hidden]
        # only the mark where there is no room for its word
        cell = lambda state: state if length(state) < each else re.sub(r'(\S) [^\033]*', r'\1', state, count=1)
        every, last = list(run.tests), shown[-1] if shown else None
        below = len(every) - 1 - every.index(last) if shown else more    # the rest of what is left out stands above it, or between
        for t in shown:
            row = fit(t, first_wide) + ''.join(fit(cell(run.state(t, d)), each - 1) + ' ' for d in devices)
            rows.append(paint(fit(ANSI.sub('', row), wide - 4), 'chosen') if here and t == list(run.tests)[self.test] else row)
        where = f'{self.test + 1}/{len(run.tests)} · ' if here else f'Tab: {more} more · ' if more else ''
        return box('¹tests' + (' · ↑↓' if here else ''), rows, wide, high, where + paint(f'{len(through)}/{len(run.tests)} passed', 'green' if len(through) == len(run.tests) else 'grey'),
                   more=(more > below, below > 0))

    def box_checks(self, wide, high):
        listed, room = self.listed(), high - 3
        self.back = max(0, min(self.back, len(listed) - 1))
        at = len(listed) - 1 - self.back
        end = min(len(listed), max(room, at + 1 + room // 3)) if self.back else len(listed)
        rows = [paint(fit(f"{'TIME':<10}{'DEVICE':<11}{'TEST':<19} CHECK", wide - 4), 'heads')]
        for i, c in enumerate(listed[max(0, end - room):end], max(0, end - room)):
            colour, mark = MARKS[c['result']]
            row = f"{paint(c['at'], 'grey')}  {fit(c['device'], 10)} {paint(fit(c['test'], 18), 'grey')}  {paint(mark + ' ' + c['check'], colour)}"
            rows.append(paint(fit(ANSI.sub('', row), wide - 4), 'chosen') if i == at else row)
        if not listed: rows.append('Everything passed so far.' if self.only_bad and self.run.checks else 'Nothing yet.')
        where = 'newest' if not self.back else f'{at + 1}/{len(listed)}'
        return box('²checks' + (' · not passed' if self.only_bad else '') + (f' · {self.chosen()}' if self.chosen() else ''), rows, wide, high, paint(where, 'grey'),
                   more=(end > room, end < len(listed)))

    def box_check(self, wide, high):
        c, inner = self.selected(), wide - 4
        if not c: return box('³check', [], wide, high)
        colour, mark = MARKS[c['result']]
        rows = [paint(x, colour) for x in wrap(f"{mark} {c['check']}", inner)]
        if c.get('said'):    # the run itself said it
            who = f"about {c['test']}" + (f" on {c['device']}" if c['device'] != 'run' else '')
            rows += [paint(x, 'grey') for x in wrap(f"said by the run, {who} · {c['at']}", inner)]
            why = wrap(MEANS[c['result']] + c['why'], inner)
            return box('³message', rows + why[:max(1, high - 2 - len(rows))], wide, high, paint(c['result'], colour))
        rows += [paint(x, 'grey') for x in wrap(f"{c['test']} step {c['step']} · {c['device']}, Android {c['android']}, {c['screen']} · {c['at']}", inner)]
        picture = paint('o', 'bold') + paint(' picture: ' + Path(c['picture'] or 'none').name, 'grey')
        why = wrap(MEANS[c['result']] + c['why'], inner)
        return box('³check', rows + why[:max(1, high - 3 - len(rows))] + [picture], wide, high, paint(c['result'], colour))

    def box_eye_monster(self, wide, high):
        now, fight = time.time(), self.fight
        fight.update(now)
        rows = eye_monster.picture(int(now * 5), wide - 4, high - 2, fight.dying(now), fight.scale(now)) if high > 2 else []
        over = {}    # each -1 where it fell, rising a little as it fades
        for across, down, when in fight.marks:
            j = int(down * len(rows) - (now - when) / eye_monster.MARK * 2)
            i = int(across * (wide - 6))
            if 0 <= j < len(rows): over.setdefault(j, {}).update({i: '-', i + 1: '1'})
        return box('³Eye Monster', [in_blocks(row, over.get(j)) for j, row in enumerate(rows)], wide, high)

    def box_party(self, wide, high):
        """The four heads beside each other, with their names; as many as there is room for."""
        each = (wide - 4) // len(party.HEADS)
        names = [name for name in party.HEADS][:max(1, (wide - 4) // max(each, party.WIDE))]
        each, before = max(each, party.WIDE), (max(each, party.WIDE) - party.WIDE) // 2
        glad = self.fight.cheering(time.time())
        heads = [party.head(name, int(time.time() * 5), glad is not None) for name in names]
        blank = lambda n: [(None, None)] * n
        rows = [in_blocks([x for head in heads for x in (*blank(before), *head[j], *blank(each - before - party.WIDE))]) for j in range(party.HIGH)]
        gained = paint(''.join(f"{'+10 EXP':^{each}}" for _ in names), 'green') if glad is not None and glad < 2.5 else ''
        room = (high - PARTY_HIGH) // 2    # the lines above the heads
        rises = 1 if glad is not None and glad > 1.2 and room > 1 else 0    # it floats up a line
        lines = [''] * (room - 1 - rises) + [gained] + [''] * rises if room else []
        return box('⁴party', lines + rows + [paint(''.join(f'{name:^{each}}' for name in names), 'bold')], wide, high)

    def box_todo(self, wide, high):
        """One line for each thing to do; run.py ticks them off as their checks pass."""
        items, room = self.items(), high - 2
        if not items: return box('⁵to do' + (' · ↑↓' if self.within == 'todo' else ''), [paint(f'nothing on {self.chosen()}', 'grey')], wide, high)
        colours = {'PASS': 'green', 'FAIL': 'red', 'STUCK': 'orange', 'next': 'blue', 'later': 'grey'}
        most = max(len(remedies.boxes(x)) for x in items)
        boxes = lambda x: fit(''.join(paint(box, colours[what]) for box, what in remedies.boxes(x)), 3 * most)
        before = lambda x: f"{', '.join(x['open'])}: {x['check']} ({x['test']} {x['step']}) → open since a run before; not in this one"
        rows = [paint(fit(ANSI.sub('', boxes(x)), 3 * most) + ' ' + before(x), 'grey') if x['elsewhere'] else
                f'{boxes(x)} {paint(remedies.words(x), colours[remedies.state(x)])}' for x in items]
        self.item = max(0, min(self.item, len(items) - 1))
        first = 0
        if self.within == 'todo':
            rows[self.item] = paint(fit(ANSI.sub('', rows[self.item]), wide - 4), 'chosen')
            first = max(0, min(self.item - room // 2, max(0, len(items) - room)))
        done, mine = sum(map(remedies.through, items)), sum(not x['elsewhere'] for x in items)
        more = f'{self.item + 1}/{len(items)} · ' if self.within == 'todo' else f'Tab: {len(items) - room} more · ' if len(items) > room else ''
        return box('⁵to do' + (' · ↑↓' if self.within == 'todo' else ''), rows[first:], wide, high, more + paint(f'{done}/{mine} done', 'green' if done == mine else 'yellow'),
                   more=(first > 0, first + room < len(items)))

    def box_log(self, wide, high):
        device = self.chosen()
        lines = [(device, line) for line in self.run.log(device)] if device else self.run.all_logs()
        names = min(10, max(map(len, self.run.devices), default=0)) + 1
        rows = []
        for whose, line in lines[-400:]:
            colour = {'PASS': 'green', 'FAIL': 'red', 'STUC': 'yellow'}.get(line[:4]) or ('bold' if line[:2] in ('##', '==') else None)
            # with all of them together each line says whose it is
            mine = '' if device else paint(fit(whose, names - 1), OWN[self.run.devices.index(whose) % len(OWN)]) + ' '
            rows += [mine + paint(x, colour) for x in wrap(line, wide - 4 - length(mine))]
        room = high - 2
        self.log_back = max(0, min(self.log_back, len(rows) - room))
        end = len(rows) - self.log_back
        return box(f"⁴log · {device or 'all'}", rows[max(0, end - room):end], wide, high, paint('[ ]', 'bold'),
                   more=(end > room, end < len(rows)))

    def foot(self, wide):
        keys = [('1-5', 'Boxes'), ('←→', 'Device'), ('↑↓', {'todo': 'To do', 'tests': 'Test'}.get(self.within, 'Check')), ('Tab', 'Next box'), ('G', 'Newest'), ('f', 'All' if self.only_bad else 'Not passed'),
                ('o', 'Picture'), ('p', 'Go on' if self.held else 'Hold'), ('?', 'Help'), ('q', 'Quit')]
        if self.said: return [paint(fit(' ' + self.said, wide), 'chosen')]
        return [fit(''.join(f"{paint(k, 'bold')}{paint(f' {w} ', 'chosen')} " for k, w in keys), wide)]

    def bar(self, wide):
        """The foot in one of the other looks, with its shadow below. Esc leaves the look, not the viewer; the other keys work too."""
        paper, text, bold, shadow, around = BARS[self.look]
        out, said = ' ESC to FLEE! ' if self.look == 'eye_monster' else ' ESC to exit ', self.said or JOKES[self.look]
        if not self.said:
            if self.look == 'pc98' and time.time() % 1.6 < .5: text = '505050'    # it flickers a little
            if self.look == 'ega': said += ' ' + '_ '[int(time.time() * 2) % 2]    # the cursor waits
        return [ink(text, paper) + fit(' ' + said, wide - 1 - len(out)) + ink(text, paper) + ink(bold, paper) + out + ink(shadow, around) + '▄',
                ink(shadow, around) + ' ' + '▀' * (wide - 1) + OFF]


# --- the terminal


class Keys:
    """Keys as they are pressed, without Enter, on Windows and elsewhere."""

    def __enter__(self):
        if os.name == 'nt':
            os.system('')    # turns the drawing codes on in an older Windows terminal
            # there a click into the window selects text, and everything stands still until Esc: not in here
            import ctypes
            self.console = ctypes.windll.kernel32.GetStdHandle(-10)
            self.before = ctypes.c_uint32()
            if ctypes.windll.kernel32.GetConsoleMode(self.console, ctypes.byref(self.before)):
                ctypes.windll.kernel32.SetConsoleMode(self.console, (self.before.value & ~0x40) | 0x80)
        else:
            import termios
            import tty
            self.before = termios.tcgetattr(sys.stdin)
            tty.setcbreak(sys.stdin)
        print('\033[?1049h\033[?25l\033[?7l', end='', flush=True)    # a screen of its own, no cursor, no wrapping
        return self

    def __exit__(self, *_):
        print(OFF + '\033[?7h\033[?25h\033[?1049l', end='', flush=True)
        if os.name == 'nt':
            import ctypes
            if self.before.value: ctypes.windll.kernel32.SetConsoleMode(self.console, self.before.value | 0x80)
        else:
            import termios
            termios.tcsetattr(sys.stdin, termios.TCSADRAIN, self.before)

    def pressed(self, secs):
        """The key pressed within secs, by name, or None."""
        end = time.time() + secs
        if os.name == 'nt':
            import msvcrt
            while not msvcrt.kbhit():
                if time.time() > end: return None
                time.sleep(.02)
            k = msvcrt.getwch()
            if k in '\x00\xe0': return dict(H='up', P='down', K='left', M='right', I='pageup', Q='pagedown', G='home', O='end').get(msvcrt.getwch())
        else:
            import select
            if not select.select([sys.stdin], [], [], secs)[0]: return None
            k = os.read(sys.stdin.fileno(), 8).decode('utf8', 'ignore')
            if k.startswith('\033') and len(k) > 1:
                return {'A': 'up', 'B': 'down', 'C': 'right', 'D': 'left', 'H': 'home', 'F': 'end', '5~': 'pageup', '6~': 'pagedown'}.get(k[2:])
        return {'\r': 'enter', '\n': 'enter', '\t': 'tab', '\033': 'esc', '\x03': 'q'}.get(k, k if k in ('G', 'P', 'W') else k.lower())


def full_screen(run):
    view, before, size, look_before = View(run), None, None, None
    with Keys() as keys:
        while True:
            wide, high = shutil.get_terminal_size()
            try:
                if not view.held: run.read()
                now = view.draw(wide, high)
            except Exception as e:    # files change while they are read: the next look is as good as new
                now = [fit(f' {type(e).__name__}: {e}; trying again', wide)]
            if view.look: now = [in_look(row, LOOKS[view.look]) for row in now]
            if before is None or len(now) != len(before) or size != (wide, high) or look_before != view.look:
                before = None
                print(LOOKS.get(view.look, {}).get(OFF, OFF) + '\033[2J', end='')
            look_before = view.look
            # every row fills its line: clearing the rest of it after the last column would take the border with it
            # only the rows that are new: otherwise the whole screen is written each time something in it moves
            if now != before: print(''.join(f'\033[{i};1H{x}' for i, x in enumerate(now, 1) if not before or i > len(before) or x != before[i - 1]), end='', flush=True)
            size = wide, high
            before = now
            k = keys.pressed(.15 if view.look == 'eye_monster' else .3)
            try:
                if k and not view.key(k): return
            except Exception as e: view.said = f'that key did nothing: {type(e).__name__}: {e}'


def plain(run, once):
    """The run in lines, one for each check."""
    print(f'Watching {run.out}', flush=True)
    number = told = 0
    while True:
        run.read()
        if number != run.number:
            number, told = run.number, 0
            print(f"\n{run.began}  {', '.join(run.tests)} on {', '.join(run.devices)}", flush=True)
        for c in run.checks[told:]:
            print(f"{c['at']}  {c['device']:<11}{MARKS[c['result']][1]} {c['check']}  ({c['test']})", flush=True)
            if c['result'] == 'PASS' or (c.get('said') and not c['why']): continue
            for row in (MEANS[c['result']] + c['why'][:800], *([] if c.get('said') else [f"picture: {c['picture']}"])): print(' ' * 12 + row, flush=True)
        if run.result and (told < len(run.checks) or once): print(f'{run.ended}  {ENDS[run.result][1]}', flush=True)
        told = len(run.checks)
        if once and run.result: return
        time.sleep(.3)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--out', default=str(HERE / 'out'), help='the folder to watch, when run.py was given another one')
    p.add_argument('--plain', action='store_true', help='lines instead of a full screen')
    p.add_argument('--once', action='store_true', help='with --plain: stop when the run is done')
    a = p.parse_args()
    sys.stdout.reconfigure(encoding='utf8')
    run = Run(a.out)
    try:
        if a.plain or a.once or not sys.stdout.isatty() or not sys.stdin.isatty(): plain(run, a.once)
        else: full_screen(run)
    except KeyboardInterrupt: pass


if __name__ == '__main__': main()
