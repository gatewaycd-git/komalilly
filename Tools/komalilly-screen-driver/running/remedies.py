# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The to-do list of a run: one short line for each check that didn't pass, ticked off by itself once the check passes
on the devices it didn't pass on, in this run or a later one. Kept in todo.json in the output folder."""
import re
from pathlib import Path

from driver import disk

SPEAKS = {'run': 1}    # frame.py: what a ToDo holds
GOT_ON = 'could get on with the test'    # the check's name when a test got stuck: done once the whole test passes

# What to do about trouble the driver knows, by what it says. Anything else: look at the check itself.
KNOWN = [
    (r'the keyboard covers', 'correct the app: the field has to move up above the keyboard'),
    (r'which is out of order', 'correct the module'),
    (r'the tool itself hung or ended', 'correct the step that never ends, or ends the program'),
    (r'no step is called|it has no "|it needs "|: while (parsing|scanning)', 'correct the test: run.py TEST --check'),
    (r'too slow to tell', 'restart the device or close what keeps it busy'),
    (r'restarted during the test', 'see why the device restarted'),
    (r'the device does not answer|TimeoutExpired', 'unlock the device and check its connection'),
    (r'the emulator', 'start the emulator again'),
    (r'is not installed', 'install the app'),
    (r'is not set: give it in the environment', 'set what is missing in the environment'),
    (r'URLError|ConnectionRefused|timed out|Connection refused', 'start the test server'),
    (r'HTTP Error 40[13]', "correct the test server's account"),
    (r'HTTP Error 404', 'correct the address: the server has no such thing'),
    (r'was not copied', 'check the space on the device'),
    (r'the command failed', 'correct the command, or clear what an earlier run left'),
    (r'not the test app|the app is not in front', 'close the other app'),
    (r'an unknown screen', 'add the screen to project.yaml'),
    (r'nothing here is called|no field called', 'correct the label in the test'),
    (r'^(KeyError|TypeError|AttributeError|NameError|IndexError|ValueError)', 'correct the driver'),
]


# Trouble the driver deals with itself on an emulator (it restarts one that is slow, gone or hangs, and does the test
# again): said as such, so nobody steps in before it is clear that this failed too (owner, 20 Dec)
ITSELF = [
    (r'too slow to tell', 'nothing to do yet: the driver restarts the emulator itself and does the test again'),
    (r'restarted during the test', 'nothing to do yet: the emulator was started again, the test is done again'),
    (r'the device does not answer|TimeoutExpired', 'nothing to do yet: the driver gives the emulator a minute, then '
                                                   'starts it again itself and does the test again'),
]


# what stops a test and is not the device's doing: the test, a module or this computer's settings
NOT_ITS = [r'no step is called|it has no "|it needs "|: while (parsing|scanning)', r'which is out of order', r'is not set: give it in the environment', r"the test's own flags"]


def not_the_device(why):
    """Whether a test got stuck for something that would be the same on any device: putting this one right won't help."""
    return any(re.search(pattern, why) for pattern in NOT_ITS)


def remedy(check, advice, tried_again=False):
    """What to do about a check that didn't pass, in a few words. tried_again: the driver already restarted the device
    and did the test again for this, so it won't once more (it tries once): then it is for people."""
    if str(check.get('serial', '')).startswith('emulator-') and not tried_again:
        itself = next((what for pattern, what in ITSELF if re.search(pattern, check['why'])), None)
        if itself: return itself
    known = next((what for pattern, what in (*advice.items(), *KNOWN) if re.search(pattern, check['why'])), None)
    if known: return known
    if check['result'] == 'STUCK': return 'get past this step'
    return 'find the crash' if check['check'] == 'the app did not crash' else 'correct the app or the test'


class ToDo:
    """The list, kept in step with the checks as they come."""

    def __init__(self, out, advice, again=0, carried=False):
        """carried: the run goes on in another core (run.py --core): the list is taken as that one left it."""
        self.again = again    # how many times what is ticked off has to pass again
        self.advice = advice    # the project's own, {pattern: what to do}
        self.path = Path(out, 'todo.json')
        if carried: self.items = read(out)
        else: self.items = [{**x, 'done': [], 'owed': {}, 'again': again} for x in read(out) if x['open']]    # what was done before this run is off the list

    def find(self, test, check): return next((x for x in self.items if (x['test'], x['check']) == (test, check)), None)

    def take(self, check):
        """A check came in: it goes on the list, or is ticked off."""
        if check['result'] == 'PASS': self.tick(check['test'], check['check'], check['device']); return
        item = self.find(check['test'], check['check'])
        if not item:
            item = {'test': check['test'], 'check': check['check'], 'open': [], 'done': [], 'again': self.again, 'owed': {}}
            self.items.append(item)
        # the driver deals with some trouble itself, once per device: a second time it is said as anything else (review)
        tried = check['device'] in item.get('itself', [])
        what = remedy(check, self.advice, tried_again=tried)
        if any(what == text for _, text in ITSELF): item.setdefault('itself', []).append(check['device'])
        elif tried: what = f'the driver restarted it and tried again already; {what}'
        item.update(step=check['step'], result=check['result'], what=what, why=check['why'], picture=check['picture'])
        item['done'] = [d for d in item['done'] if d != check['device']]
        if check['device'] not in item['open']: item['open'].append(check['device'])
        item['fixed'] = [d for d in item.get('fixed', []) if d != check['device']]    # it didn't help
        self.write()

    def paused(self, device, tests):
        """This device got stuck in all of these for the same reason: that is one thing to do, said at the last of them."""
        item = next((x for x in reversed(self.items) if device in x['open'] and x['result'] == 'STUCK' and x['test'].split(' (')[0] == tests[-1].split(' (')[0]), None)
        if not item: return
        item['what'] = f"{device} waits: stuck the same way in {' and '.join(tests)}, so its state looks wrong; put it right, then --fixed, and --resume -d {device}"
        self.write()

    def fixed(self, tests, devices):
        """A fix was told: these wait to be done again, on all devices or those named."""
        for item in self.items:
            if item['test'] in tests or item['test'].split(' (')[0] in tests:
                item['fixed'] = [d for d in item['open'] if not devices or d in devices]
                item['again'] = max(item.get('again', 0), self.again)
        self.write()

    def from_now(self, again):
        """Everything on the list has to pass again so many times, what was ticked off already too: see Worker.from_now()."""
        self.again = max(self.again, again)
        for item in self.items: item['again'] = max(item.get('again', 0), self.again)
        self.write()

    def owe(self, device, tests):
        """What has to pass again on this device, {test: how many times}."""
        for item in self.items:
            if device not in item['open'] + item['done']: continue
            left = tests.get(item['test'], 0)
            item['owed'] = {**{d: n for d, n in item.get('owed', {}).items() if d != device}, **({device: left} if left else {})}
            item['again'] = max(item.get('again', 0), left)
        self.write()

    def passed(self, test, device):
        """A whole test passed, so nothing in it is open on this device."""
        for item in self.items:
            if item['test'] == test: self.tick(test, item['check'], device)

    def tick(self, test, check, device):
        for x in self.items:
            if (x['test'], x['check']) == (test, check) and device in x['open']:
                x['open'].remove(device)
                x['done'].append(device)
                if x.get('again'): x.setdefault('owed', {})[device] = x['again']    # until its test ends, see owe()
                self.write()

    def write(self):
        # whole or not at all; a reader that has it open just then is waited for, never written over (see disk.py)
        try: disk.write_json(self.path, self.items, backup=True, indent=2)
        except OSError as e: print(f'the to-do list could not be written: {e}; the next change writes it again', flush=True)


def read(out): return disk.read_json(Path(out, 'todo.json'), [])


def waits(item):
    """Whether a fix was told, and it waits to be done again."""
    return bool(item['open']) and set(item['open']) <= set(item.get('fixed', []))


def through(item):
    """Whether nothing is left to do about it: it passed, and passed again as often as it had to."""
    return not item['open'] and not item.get('owed')


def state(item):
    """What its next box stands for: FAIL, STUCK, next (it waits to be done, again) or PASS (nothing is left to do)."""
    if through(item): return 'PASS'
    return item['result'] if item['open'] and not waits(item) else 'next'


def boxes(item):
    """One for each time it has to pass, as (box, what it stands for): [✗] failed, [ ] stuck or still to be done, [✓] passed.
    All of one width: terminals draw ☑ and ☐ in different ones."""
    again, now = item.get('again', 0), state(item)
    left = again + 1 if item['open'] else max(item.get('owed', {}).values(), default=0)
    ahead = [('[✗]' if now == 'FAIL' else '[ ]', now)] + [('[ ]', 'later')] * (left - 1) if left else []
    return [('[✓]', 'PASS')] * (again + 1 - left) + ahead


def words(item):
    """tablet: says that the folder is missing (missing-folder 4) → restart the device"""
    if item.get('over') and not item['open'] and not through(item): what = 'passes, but the run ended before it was checked again'    # see watch-out.py
    else: what = 'done' if through(item) else 'fixed, waits to be done again' if waits(item) else item['what'] if item['open'] else 'passes, will be checked again'
    return f"{', '.join(item['open'] or item['done'])}: {item['check']} ({item['test']} {item['step']}) → {what}"


def line(item): return f"{''.join(box for box, _ in boxes(item))} {words(item)}"
