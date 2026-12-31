# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The steps any app's test can use, and what turns a test file's lines into them.

A step is a function of the device and the step's value, named with @step. It may return (ok, why not) to be a check,
or anything else to be kept with "save as".
"""
import base64
import io
import json
import re
import time
import urllib.request

from PIL import Image

from . import private
from .droid import PICKERS, TOO_SLOW, Over, Stuck

STEPS = {}
STEPS_OF = None    # the module that is being loaded, see modules.py


def step(name, needs=None):
    """needs: what a device must have for it (devices.yaml), or a function that says so from what the step is given."""
    def add(f):
        if STEPS_OF and name in STEPS: raise ValueError(f'there is a step "{name}" already')
        STEPS[name], f.needs = f, needs
        return f
    return add


def rx(text):
    """How a test names something on screen: its whole label; ~text for a part of it; /text/ for a pattern."""
    text = str(text)
    if len(text) > 2 and text.startswith('/') and text.endswith('/'): return text[1:-1]
    if text.startswith('~'): return re.escape(text[1:])
    return '^' + re.escape(text) + '$'


def several(x): return x if isinstance(x, list) else [x]


# --- on screen


@step('start app')
def start_app(d, _): d.start()


@step('start point')
def start_point(d, _):
    """Where every test begins. The app is ended and opened again, so nothing is left of the last test; with --stay it
    goes on as it is: the driver looks where it is and finds the way from there."""
    if d.stay:
        if d.look().pkg not in (d.pkg, *PICKERS): d.start()
        print(f'    starting from: {d.where()}')
        d.to_start()
    else:
        d.meant_to_run = False
        d.sh(f'am force-stop {d.pkg}')
        d.start()


@step('end app')
def end_app(d, _):
    """Ends it, so that nothing it had in memory is left. "start app" opens it again."""
    d.meant_to_run = False
    d.sh(f'am force-stop {d.pkg}')


@step('leave app')
def leave_app(d, _):
    """To the device's own home screen, as when changing to another app."""
    d.meant_to_run = False    # Android may end it meanwhile
    d.sh('input keyevent 3')
    time.sleep(2)


@step('tap')
def tap(d, text, then=None, number=1, within=10, below=None):
    """then: what has to come of it. number: which one, when there are several (-1: the last). below: the first one under
    that label, on a page with the same button on every card. Of those under it, the one in the label's own card comes
    first, then one in its pane, and only then one elsewhere: on a wide screen the list beside the page can have an
    entry of the same name lower down (17 Dec: Settings' own "Find details", not the one on a library's card)."""
    if below:
        def kin(a, b):
            """How many elements around a are around b too: more = closer together in the page."""
            around = set()
            while a: around.add(id(a)); a = a.parent
            shared = 0
            while b: shared += id(b) in around; b = b.parent
            return shared

        def under(s):
            top = s.find(rx(below))
            found = [n for n in s.nodes if n.y > top.y and re.search(rx(text), n.label or '')] if top else []
            return top and min(found, key=lambda n: (-kin(top, n), n.y), default=None)
        s, n = d.reveal(None, test=under)
        if not n: s, n = further_down(d, rx(below), rx(text))
        if not n: d.stop(f'there is no {text} below {below}', s)
        if n.target().a.get('enabled') != 'true': d.stop(f'{text} below {below} is there but greyed out', s)
        d.guard(s); d.touch(n.target().x, n.target().y)
        if then and not d.until(rx(then), within, then): d.stop(f'{text} below {below} did not bring {then}')
        return
    d.tap(rx(text), i=number - 1 if number > 0 else number, expect=rx(then) if then else None, secs=within)


def further_down(d, label, text):
    """The first text after this label, where the two are too far from each other to be on the screen together: goes on
    from the label in small steps, in its own list. What is there once the label has gone out at the top is below it."""
    s, top = d.reveal(label)
    lists = [b for b in s.nodes if top and b.on('scrollable') and b.box[0] <= top.x <= b.box[2] and b.box[1] <= top.y <= b.box[3]]
    if not lists: return s, None
    within = min(lists, key=lambda b: b.w * b.h).box
    inside = lambda n: within[0] <= n.x <= within[2] and within[1] <= n.y <= within[3]
    for _ in range(12):
        above = next((n.y for n in s.nodes if inside(n) and re.search(label, n.label or '')), within[1])
        found = min((n for n in s.nodes if inside(n) and n.y > above and re.search(text, n.label or '')), key=lambda n: n.y, default=None)
        if found: return s, found
        before = s.key(); d.guard(s); d.swipe_in(within, True, .3); s = d.still(3)
        if s.key() == before: break
    return s, None


def switch_of(s, label):
    """The switch or box that belongs to this label: around it, or a node of its own in the same row."""
    n = s.find(label)
    if not n: return None
    if n.target().on('checkable'): return n.target()
    those = [x for x in s.nodes if x.on('checkable')]
    beside = [x for x in those if x.box[1] - 40 <= n.y <= x.box[3] + 40]
    if beside: return min(beside, key=lambda x: abs(x.y - n.y))
    # In a narrow pane the label and the text under it take several lines, and the switch is level with the middle of
    # both (24 Dec: Settings on Android 12 held sideways). Not just the next switch further down: that can be another's
    under = [x for x in s.nodes if x.label and abs(x.box[0] - n.box[0]) <= 4 and x.box[1] >= n.box[3] - 4]
    text = min(under, key=lambda x: x.box[1], default=None)
    return next((x for x in those if text and abs(x.y - (n.box[1] + text.box[3]) // 2) <= 12), None)


@step('switch')
def switch(d, label, to):
    """Turns the switch or box with this label on (true) or off (false); nothing when it is that already."""
    its = lambda s: switch_of(s, rx(label))
    s, n = d.reveal(None, test=its)
    if not n: d.stop(f'there is no switch {label}', s)
    if n.on('checked') == bool(to): return
    d.touch(n.x, n.y)
    if not d.until(lambda s: (x := its(s)) and x.on('checked') == bool(to), 10, ''): d.stop(f'the switch {label} did not turn')


@step('fill')
def fill(d, field, value, secret=False): d.fill(rx(field), str(value), secret)


@step('back')
def back(d, _): d.back()




def becomes(d, test, within):
    """Looks until test(screen) says (True, ...). What is wrong is only believed when a later look says the same.

    Passing needs no second look, as long as test only says True to something it has seen."""
    first = time.time(); end = first + within
    confirmed, slowest = False, 0
    while True:
        began = time.time()
        screen = d.look()
        slowest = max(slowest, time.time() - began)
        try: ok, why = test(screen)
        except Stuck:    # another app in front, or nothing yet: quirks/status-bar-for-a-moment.py (Android 8)
            if time.time() > first + (d.quirk('other_app_for_a_moment') or 0): raise
            d.pause(.5); continue
        if ok: return True, ''
        if time.time() > end:
            if confirmed and slowest > TOO_SLOW:
                raise Stuck(f'the device was too slow to tell: one look at the screen took {slowest:.0f} s; {why}')
            if confirmed: return False, why
            confirmed = True
        d.pause(.5)


def words_of(d, s):
    """The words on screen, to say that something is not among them: an empty screen, or another app's, proves nothing."""
    if s.pkg != d.pkg: raise Stuck(f'the app is not in front, {s.pkg} is')
    if not s.labels(): raise Stuck('there are no words on this screen: check for something that is there instead')
    return s.labels()


@step('wait for')
def wait_for(d, text, within=15):
    return becomes(d, lambda s: (s.find(rx(text)), f'not in {within} s; there: {s.labels()}'), within)


@step('wait until gone')
def wait_until_gone(d, text, within=30):
    return becomes(d, lambda s: (words_of(d, s) and not s.find(rx(text)), f'still there after {within} s'), within)


@step('see')
def see(d, texts, within=10):
    """All of it is there, scrolled to if it has to be."""
    def all_there(s):
        missing = [t for t in several(texts) if not s.find(rx(t)) and not d.reveal(rx(t))[1]]
        return not missing, f'missing: {missing}; there: {d.look().labels() if missing else ""}'
    return becomes(d, all_there, within)


@step('do not see')
def do_not_see(d, texts):
    def none_there(s):
        there = [t for t in several(texts) if words_of(d, s) and s.find(rx(t))]
        return not there, f'there: {there}'
    return becomes(d, none_there, 2)


@step('count')
def count(d, text, expected, within=10):
    def right(s):
        n = sum(bool(re.search(rx(text), x)) for x in words_of(d, s))
        return n == expected, f'there are {n}; there: {s.labels()}'
    return becomes(d, right, within)


@step('mostly')
def mostly(d, colour, within=15):
    """The middle of the screen is at least a third this colour ("#aa1e1e"): which page is shown, where there are no words
    to read. The middle is a square as wide as the screen's short side: an upright page leaves most of a wide screen empty."""
    wanted = tuple(int(colour[i:i + 2], 16) for i in (1, 3, 5))
    end = time.time() + within
    while True:
        shown = Image.open(io.BytesIO(d.picture())).convert('RGB')
        side = min(shown.size)
        left, top = (shown.width - side) // 2, (shown.height - side) // 2
        small = shown.crop((left, top, left + side, top + side)).resize((60, 60))
        near = sum(all(abs(a - b) <= 24 for a, b in zip(p, wanted)) for p in small.getdata()) / 3600
        if near >= 1 / 3: return True, ''
        if time.time() > end: return False, f'only {near:.0%} of the middle of the screen is'
        d.pause(1)


@step('picture')
def picture(d, name): d.shot(name)


@step('turn device')
def turn_device(d, way):
    """upright, sideways, or back to how the device itself decides."""
    if way == 'by itself':
        d.turned_to = None
        d.sh('settings put system accelerometer_rotation 1')
    else:
        now = d.look()
        # always said, also when it lies right already: with its own turning off, Android goes by what was said last
        # (23 Dec: a tablet lying on its side was asked for sideways, and stood up)
        d.turned_to = now.turned if now.wide == (way == 'sideways') else (now.turned + 1) % 2
        d.sh(f'settings put system user_rotation {d.turned_to}')
        d.sh('settings put system accelerometer_rotation 0')
        time.sleep(2)
        if d.look().wide != (way == 'sideways'): d.stop(f'the device did not turn {way}')


@step('go')
def go(d, _, until, when):
    """Finds the way to a screen: until it is there, does the steps of whichever known screen is shown."""
    ways = [(str(w['see']), rx(d.test.value(w['see'])), lambda w=w: d.test.run(w['do'])) for w in when]
    d.go(rx(until), ways + d.anywhere)    # its own answer to a question of Android's comes first


# --- files and commands on the device


@step('push')
def push(d, file, to):
    said = d.adb('push', d.test.file(file), to, timeout=600)
    if 'error' in said: d.stop(f'{file} was not copied: {said.strip()}')


@step('shell')
def shell(d, command):
    """Runs it on the device; a command that fails stops the test, as what comes after it would prove nothing."""
    done = d.sh(f'({command}) 2>&1; echo "=$?"').strip()
    said, told, code = done.rpartition('=')
    # the connection went: whether it was carried out isn't known, so not once more here, but the whole test again
    if not told or not code.isdigit(): raise Over('the device was too slow to tell: the command gave no answer')
    if code != '0': d.stop(f'the command failed ({code}): {said.strip()[:200]}')
    return said.strip()


@step('output')
def output(d, command, expected, within=0):
    """What a command on the device prints."""
    end = time.time() + within
    while True:
        said = d.sh(command).strip()
        if said == str(expected) or time.time() > end: return said == str(expected), f'it printed {said!r}'
        time.sleep(2)


# --- other


@step('wait')
def wait(d, seconds): d.pause(float(seconds))


@step('repeat')
def repeat(d, times, do):
    for _ in range(times): d.test.run(do)


@step('run')
def run(d, file): d.test.include(file)


@step('web', needs=lambda line: 'test server' if line.get('method', 'GET') != 'GET' else None)
def web(d, url, method='GET', user=None, password=None, send=None, pick=None, expected=None, within=0):
    """Asks a server something, from this computer. pick: the part of its answer to keep, "content.0.id". With expected
    it is a check, asked again until that part is it."""
    if expected is not None:
        end = time.time() + within
        while True:
            try: found = web(d, url, method, user, password, send, pick)
            except (KeyError, IndexError, TypeError): found = None    # the answer has no such part (yet)
            ok = str(found) == str(expected)
            if ok or time.time() > end: return ok, f'the server says {found!r}, not {expected!r}'
            d.pause(2)
    private.know_sign_in(user, password)
    r = urllib.request.Request(url, method=method, data=None if send is None else json.dumps(send).encode())
    r.add_header('Content-Type', 'application/json')
    if user: r.add_header('Authorization', 'Basic ' + base64.b64encode(f'{user}:{password}'.encode()).decode())
    with urllib.request.urlopen(r, timeout=30) as answer: body = answer.read()
    found = json.loads(body) if body else None
    for part in pick.split('.') if pick else []: found = found[int(part) if part.isdigit() else part]
    return found

