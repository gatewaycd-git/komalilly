# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""droid.py: drives the test app by what is on its screen, on any size, orientation and Android version.

- Screen: the parsed screen. Elements are found by label; the thing tapped is the clickable element around the label.
- Dev.tap / fill: scroll the element into view, keep clear of the keyboard, wait until it stands still, act, and
  check that it worked. fill() finds a field by its label, types only once that field has the focus, and reads it back.
- Dev.go(goal, steps): looks which of the known screens is shown and does that one's step, until the goal is shown.
  An unknown screen, or a step that changes nothing three times, stops the run with a picture: it never taps on.
"""
import html
import contextlib
import io
import os
import re
import shutil
import socket
import struct
import subprocess
import threading
import time
from pathlib import Path

from PIL import Image

from . import disk, private
from .ear import SYSTEM, Ear


def find_adb():
    """adb: from ADB, the PATH, or the Android SDK."""
    name = 'adb.exe' if os.name == 'nt' else 'adb'
    sdks = [os.environ.get(k) for k in ('ANDROID_HOME', 'ANDROID_SDK_ROOT')]
    places = [os.environ.get('ADB'), shutil.which('adb')] + [str(Path(s, 'platform-tools', name)) for s in sdks if s]
    found = next((p for p in places if p and Path(p).exists()), None)
    if not found: raise SystemExit('adb was not found: put it on the PATH, or set ADB or ANDROID_HOME (see README.md)')
    return found


ADB = find_adb()
PICKERS = ('com.android.permissioncontroller', 'com.google.android.permissioncontroller', 'com.android.packageinstaller',
           'com.google.android.packageinstaller', 'com.google.android.documentsui', 'com.android.documentsui')
CHOOSERS = ('android', 'com.android.intentresolver', 'com.google.android.intentresolver')    # "Open with" which app


class Stuck(Exception):
    """The driver can't go on; picture: what the screen was."""
    def __init__(self, why, picture=None):
        super().__init__(why)
        self.picture = picture


class Over(Stuck):
    """Nothing more can come of this step: the app is gone, the device hangs, its time is over. Not to be tried again."""


def fast_reader(serial, secs=90):
    """uiautomator2 for this device, or None where it isn't installed or doesn't work. It has no time limit of its own:
    with a device that hangs it waited for good, before the first step and without a word (30 Dec, Android 10)."""
    os.environ.setdefault('ADBUTILS_ADB_PATH', ADB)
    found = []

    def connect():
        try:
            import uiautomator2
            leave_no_ports(uiautomator2.core.AdbHTTPConnection)
            reader = uiautomator2.connect(serial)
            reader.dump_hierarchy()
            found.append((reader, None))
        except Exception as e: found.append((None, f'{type(e).__name__}: {e}'))

    waiting = threading.Thread(target=connect, daemon=True)
    waiting.start()
    waiting.join(secs)
    reader, why = found[0] if found else (None, f'the device did not answer within {secs} s')
    if why: print(f'reading screens the slow way: {why}')
    return reader


def leave_no_ports(connection):
    """The reader connects to adb anew for every look, a dozen times a second for each device. An ordinary goodbye keeps
    this computer's port taken for minutes: with five devices Windows ran out of them (25 Dec), and nothing could connect
    any more. The answer has been read whole by the time it is closed, so it hangs up at once and the port is free."""
    connect = connection.connect
    if hasattr(connect, 'leaves_no_ports'): return

    def connect_so(self):
        connect(self)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack('hh' if os.name == 'nt' else 'ii', 1, 0))

    connect_so.leaves_no_ports = True
    connection.connect = connect_so


def attributes(said):
    """The attributes of one node. A value with a " in it comes in single quotes (Android 10's 'ALLOW ACCESS TO "X"')."""
    return {m[1]: m[2] if m[2] is not None else m[3] for m in ATTRIBUTE.finditer(said)}


ATTRIBUTE = re.compile(r"""([\w-]+)=(?:"([^"]*)"|'([^']*)')""")


class Node:
    def __init__(self, a, parent):
        self.a, self.parent, self.kids = a, parent, []
        self.text, self.desc = html.unescape(a.get('text', '')), html.unescape(a.get('content-desc', ''))
        self.label = self.text or self.desc
        self.cls, self.pkg = a.get('class', '').split('.')[-1], a.get('package', '')
        self.box = tuple(map(int, re.findall(r'-?\d+', a['bounds'])))

    def on(self, k): return self.a.get(k) == 'true'
    @property
    def x(self): return (self.box[0] + self.box[2]) // 2
    @property
    def y(self): return (self.box[1] + self.box[3]) // 2
    @property
    def w(self): return self.box[2] - self.box[0]
    @property
    def h(self): return self.box[3] - self.box[1]

    def all(self):
        yield self
        for k in self.kids: yield from k.all()

    def target(self):
        """What a tap on this label is for: itself, or the nearest clickable element around it."""
        n = self
        while n and not (n.on('clickable') or n.on('checkable')): n = n.parent
        return n or self

    def window(self):
        n = self
        while n.parent: n = n.parent
        return n

    def seen(self, floor=None):
        """The middle of the part of it that shows: what hangs over the edge of a list it is in is cut off there.
        floor: where a bar over the bottom begins, see Screen.floor."""
        l, t, r, b = self.box; n = self.parent
        if floor is not None: b = min(b, floor)
        while n:
            if n.on('scrollable'): l, t, r, b = max(l, n.box[0]), max(t, n.box[1]), min(r, n.box[2]), min(b, n.box[3])
            n = n.parent
        return ((l + r) // 2, (t + b) // 2) if l < r and t < b else (self.x, self.y)

    def inside(self, other):
        n = self
        while n:
            if n is other: return True
            n = n.parent
        return False


# What tells whether Android itself hangs. It can do so in part: the screen is read and taps arrive, also "wm size" has an
# answer, but no job is begun and no app started any more. This asks the part that does those, and is quick where all is well.
ASK_ANDROID = 'dumpsys -t 8 activity settings'
def hangs(said): return not (said or '').strip() or 'TIMEOUT' in said


class Halted(Exception):
    """The run was stopped: another check failed somewhere (--fast)."""


NOT_THERE = re.compile(rb"device '[^']*' not found|device offline")    # what adb says of a device that went: an emulator that crashed
NOT_SENT = b'cannot connect to daemon'    # adb's own words when a command got no further than this computer: it can be sent again
TOO_SLOW = 4    # seconds for one look: a notice can come and go in between, so not seeing it proves nothing
SLOW_LOOKS = 4    # so many slow ones in a row, and the test goes no further
SLUGGISH = 2    # the same for one look while a late step is looked into; mostly it takes a tenth of that
LATE = 30    # seconds until a step is looked into whose usual time isn't known, and between two such looks
SLUGGISH_ANSWER = 1.5    # seconds for a simple question before a test; mostly it takes a tenth of one
AT_REST = .4    # a device that is well is under a tenth with nothing to do, a worn-out one over half


class Screen:
    """What is shown, without the system's own bars and the keyboard."""

    def __init__(self, xml, size=(0, 0)):
        """size: the device's own, see Dev.size()."""
        everything, stack, windows = [], [], []
        for m in re.finditer(r'<(/?)node([^>]*?)(/?)>', xml):
            if m[1]: stack.pop(); continue
            n = Node(attributes(m[2]), stack[-1] if stack else None)
            if n.parent: n.parent.kids.append(n)
            else: windows.append(n)
            everything.append(n)
            if not m[3]: stack.append(n)
        said = re.search(r'<hierarchy[^>]* rotation="(\d)"', xml)
        self.turned = int(said[1]) if said else 0    # 0 to 3 quarters
        # not from what is on it: while a screen turns, windows of both ways are there, and some reach past its edge
        self.W, self.H = size[::-1] if self.turned % 2 else size
        if not self.W: self.W, self.H = (max((n.box[k] for n in everything), default=0) for k in (2, 3))
        self.wide = self.W > self.H
        # the system's own windows that come down from the top over the app: a notification's banner, or the shade
        # pulled down. Not its bars: the one at the top is low, those at the bottom and the sides are elsewhere
        self.covers = [w.box for w in windows if w.pkg == 'com.android.systemui' and w.box[1] <= self.H * .05
                       and w.h >= self.H * .08 and w.w >= self.W * .3]
        apps = [w for w in windows if w.pkg != 'com.android.systemui' and 'inputmethod' not in w.pkg] or windows
        # Android's own window over everything: an app "isn't responding", or "keeps stopping". Known by the names of its
        # buttons, which are the same in every language
        self.hung = {n.a.get('resource-id', '')[11:]: n for n in everything if n.a.get('resource-id', '').startswith('android:id/')}
        if not any(name.startswith('aerr_') for name in self.hung): self.hung = {}
        # a bar over the app, such as a tablet's taskbar, isn't what is in front
        front = max(apps, key=lambda w: (w.h, w.w), default=None)
        apps = [w for w in apps if w.pkg in (front.pkg, *PICKERS) or w.h > self.H / 4]
        self.keyboard = any('inputmethod' in w.pkg for w in windows)
        # a question by the device itself comes before the app it is asked over
        asking = [w for w in apps if w.pkg in PICKERS]
        self.nodes = [n for w in asking or apps for n in w.all()]
        self.pkg = self.nodes[0].pkg if self.nodes else ''

    def floor(self, n):
        """Where a bar of its own window begins that lies over the bottom of what n is in, or the bottom of the screen."""
        own = n.window()
        return min((w.box[1] for w in self.nodes if not w.parent and w is not own and w.h < self.H * .25
                    and w.box[1] > self.H / 2 and w.box[0] <= n.x <= w.box[2]), default=self.H)

    def lists(self):
        """What can be scrolled, in the order to look through it: a list of choices that is open over the rest first (24
        Dec: the swipe went to the sheet behind it, and closed it), then the largest."""
        main = max((n for n in self.nodes if not n.parent), key=lambda n: n.w * n.h, default=None)
        over = lambda b: b.window() is not main
        those = [b for b in self.nodes if b.on('scrollable') and b.h > self.H * (.15 if over(b) else .25)]
        return sorted(those, key=lambda b: (not over(b), -b.w * b.h))

    def find(self, rx, i=0):
        hits = [n for n in self.nodes if n.label and re.search(rx, n.label) and n.w > 0 and n.h > 0]
        return hits[i] if -len(hits) <= i < len(hits) else None

    def has(self, *rxs): return all(self.find(r) for r in rxs)
    def labels(self):
        """The words that can be seen, each once; a web page also names what is scrolled out of sight, without a size."""
        return list(dict.fromkeys(n.label for n in self.nodes if n.label and n.w > 0 and n.h > 0))

    def field(self, label):
        """The text field with this label (the label is inside the field)."""
        for n in self.nodes:
            if n.cls == 'EditText' and label == '.': return n
            if n.cls == 'EditText' and any(re.search(label, k.label) for k in n.all() if k is not n and k.label): return n
        return None

    def key(self): return [(n.label, n.box, n.on('checked')) for n in self.nodes if n.label or n.on('clickable')]


class Dev:
    def __init__(self, serial, pkg, out, stop=None):
        self.serial, self.pkg, self.out, self.checks = serial, pkg, out, []
        self.halt = stop    # an event: set, the next thing done on the device raises Halted
        self.test = None    # the test running (run.Test)
        self.on_check = lambda check: None
        self.stay = False    # don't end the app between tests (--stay)
        os.makedirs(out, exist_ok=True)
        self.sdk = int(self.sh('getprop ro.build.version.sdk').strip() or 0)
        # what this kind of device needs besides the core, before anything is done on it (parts/quirks.py): every
        # device that is made has them, in a run, a look or a map alike
        from parts import quirks
        self.traits, self.quirks, self.quirk_said = quirks.for_device(self)
        for said in self.quirk_said: print(f'    {said}', flush=True)
        self.turn_back()
        self.lines, self.card, self.at_end = {}, None, {}    # what a test took away from around the app, see around.py
        self.made = None    # see size()
        self.on_side = None    # whether the screen has to be wide, in a test with the device on its side
        self.turned_to = None    # Android's number for how it was turned by the test, None when it wasn't
        self.reader = fast_reader(serial)
        self.ear = Ear(serial, pkg)
        self.ear.pids.update(self.sh(f'pidof {pkg}').split())    # it may be running already
        self.wake()

    # --- the device
    step_ends = None    # when the step it is in has to be done
    quirks = None    # the quirk packages this device uses (parts/quirks.py), set as its process makes it

    def quirk(self, hook, *args):
        """What this device's quirk package does instead of the core, or None: then the core does what it does
        everywhere (parts/quirks.py)."""
        return self.quirks.ask(self, hook, *args) if self.quirks else None

    def quirks_every(self, hook, *args):
        """What every quirk package of this device with this hook gives back, in order (parts/quirks.py)."""
        return self.quirks.every(self, hook, *args) if self.quirks else []

    def alive(self):
        """Says that this is getting on: run.py starts a device again that says nothing for minutes. A step that does
        this and that and never comes to an end is stopped here."""
        Path(self.out, 'alive').touch()
        if self.in_steps: self.hear()
        if self.step_ends and time.time() > self.step_ends:
            self.step_ends = None
            self.stop('this step took too long', kind=Over)
        if self.due and time.time() > self.due: self.check_up()

    # --- what the device's log says meanwhile
    in_steps = False    # in a test's own steps, which end at once when there is no point in going on
    ear = None

    def hear(self):
        """Ends the step as soon as the log says that nothing more can come of it."""
        # this first: where Android hangs every app hangs with it, which says nothing of this one
        if self.ear.jammed: why = f'the device was too slow to tell, it jammed: {self.ear.jammed}'
        elif self.ear.crashed: why = f'the app crashed or hangs: {self.ear.crashed[0]}'
        elif self.ear.ended and self.meant_to_run:
            said, self.ear.ended = self.ear.ended, ''
            self.in_steps = False    # not again from in here
            running = self.sh(f'pidof {self.pkg}').strip()
            self.in_steps = True
            if running: return    # it was started again since, by the test or by Android
            why = f'the app is not running any more: {said}'
        else: return
        self.in_steps = False
        raise Over(why)

    def complaints(self):
        """What the app's log complained of since the step it is in began, in a few words."""
        said = self.ear.since(self.began)[-3:] if self.ear else []
        return f"; the app's log meanwhile: {' | '.join(said)}" if said else ''

    began = 0

    # --- a step that takes longer than it mostly does
    due = None    # when the step it is in is late, and looked into
    patient = False    # on its second try: however long it takes, that counts
    meant_to_run = False    # the app was started, and nobody ended or left it

    def expect(self, usual, its_own):
        """A step begins. usual: the seconds it mostly takes, None when that isn't known. its_own: how long it may wait."""
        self.began, self.usual, self.its_own = time.time(), usual, its_own
        self.due = self.began + (LATE if usual is None else 2 * usual + 10)

    def check_up(self):
        """The step is late. It needn't wait to its end when the app is gone or the device is in no state to be tested."""
        self.due = None    # not again from in here
        since = time.time() - self.began
        print(f'    late: {since:.0f} s' + (f', mostly {self.usual:.0f} s' if self.usual is not None else '') + '; looked into' + self.complaints())
        if self.crashes(): raise Over('the app crashed or hangs')    # "the app did not crash" says the rest
        if self.meant_to_run and not self.sh(f'pidof {self.pkg}').strip(): raise Over('the app is not running any more')
        if hangs(self.adb('shell', ASK_ANDROID, timeout=15)): raise Over('the device was too slow to tell: Android itself hangs')
        took = []
        for _ in range(3):
            at = time.time()
            self.read_screen()
            took.append(time.time() - at)
        if sorted(took)[1] > SLUGGISH: raise Over(f'the device was too slow to tell: one look at the screen took {sorted(took)[1]:.0f} s')
        far_over = self.usual is not None and since > max(5 * self.usual + 60, 2 * self.its_own)
        if far_over and not self.patient: raise Over(f'the device was too slow to tell: this step is at {since:.0f} s, mostly {self.usual:.0f} s')
        self.due = time.time() + LATE

    def adb(self, *a, timeout=90, raw=False):
        if self.halt and self.halt.is_set(): raise Halted()
        self.alive()
        for wait in (1, 2, 4, 8, 0):
            # after one command without an answer the next ones aren't waited for that long
            try: r = subprocess.run([ADB, '-s', self.serial, *a], capture_output=True, timeout=min(timeout, 10) if self.mute else timeout)
            except subprocess.TimeoutExpired:
                self.mute = True
                raise Over(f'the device was too slow to tell: no answer to "{private.hide(" ".join(a))[:60]}" in {timeout} s')
            gone = r.returncode and NOT_THERE.search(r.stderr)
            if not gone and not (r.returncode and NOT_SENT in r.stderr): break
            if not wait and gone: raise Over('the device was too slow to tell: adb no longer finds it')
            # all devices share one adb on this computer; while it is too busy to answer, nothing reaches any of them
            if not wait: raise Over('the device was too slow to tell: adb on this computer does not answer')
            time.sleep(wait)
        self.mute = False
        return r.stdout if raw else r.stdout.decode('utf8', 'replace')

    mute = False    # the last command had no answer

    def sh(self, c, **k): return self.adb('shell', c, **k)

    def picture(self): return self.adb('exec-out', 'screencap', '-p', raw=True)

    def shot(self, name):
        p = f'{self.out}/{name}.png'
        picture = self.picture()
        if self.covered: picture = self.with_covered(picture)
        disk.write(p, picture)    # whole: a report or watch-out.py may open it the moment it is there
        return p

    covered = ()    # private values that stand readable on the screen

    def cover(self, value):
        """From now on this value is hidden in what is written down, and blacked out in every picture."""
        private.know(value)
        self.covered = (*self.covered, str(value))

    def with_covered(self, picture):
        """The picture without them. When the screen can't be read, nobody knows where they are: all of it is black."""
        image = Image.open(io.BytesIO(picture)).convert('RGB')
        try: boxes = [n.box for n in self.read_screen().nodes if any(v in f'{n.text} {n.label}' for v in self.covered)]
        except Exception as e:
            print(f'    a picture is black: the screen could not be read to cover what is private ({type(e).__name__})')
            boxes = [(0, 0, *image.size)]
        for box in boxes: image.paste('black', tuple(int(x) for x in box))
        image.save(done := io.BytesIO(), 'PNG')
        return done.getvalue()

    @contextlib.contextmanager
    def unstoppable(self):
        """What is done in here is done even when the run was stopped: putting things back."""
        halt, self.halt = self.halt, None
        try: yield
        finally: self.halt = halt

    @contextlib.contextmanager
    def crash_wanted(self):
        """A crash in here is what the test asked for: it doesn't end the step, and is forgotten afterwards."""
        was, self.in_steps = self.in_steps, False
        try:
            yield
            self.from_now()
        finally: self.in_steps = was

    def pause(self, secs):
        """Waits, unless the run is stopped."""
        self.alive()
        if self.halt and self.halt.wait(secs): raise Halted()
        if not self.halt: time.sleep(secs)

    def wake(self):
        """Screen on, lock screen away, notification shade closed: a just-started Android 12 can leave the shade pulled
        down over everything when its lock screen goes, and nothing of the app is seen then (17 Dec, three minutes lost).
        "collapse" is said even when nothing is open; a device without the command says so, and that is all."""
        self.sh('input keyevent KEYCODE_WAKEUP'); self.sh('wm dismiss-keyguard')
        self.quirks_every('woken')    # quirks/close-the-shade.py (Android 12)

    def start(self):
        """Opens it as its icon does. Not with "monkey": that turns the screen upright again when it ends."""
        which = '-a android.intent.action.MAIN -c android.intent.category.LAUNCHER'
        said = self.sh(f'cmd package resolve-activity --brief {which} {self.pkg}').split()
        if not said or not said[-1].startswith(f'{self.pkg}/'): self.stop(f'{self.pkg} has no page that its icon opens: {" ".join(said)[:200]}')
        self.wake()
        open_it = lambda: self.sh(f"am start -f 0x10200000 {which} -n '{said[-1]}'")
        in_front = lambda: self.until(lambda s: s.pkg in (self.pkg, *PICKERS), 30, 'the app in front')
        open_it()
        s = in_front()
        if s and 'documentsui' in s.pkg and not self.sh(f'pidof {self.pkg}').strip():
            # left open by an app that was ended since: it stays on top of its page, and the app never comes up
            self.sh(f'am force-stop {s.pkg}')
            open_it()
            s = in_front()
        if s and self.on_side is not None and s.wide != self.on_side and not self.until(lambda s: s.wide == self.on_side, 10, ''):
            self.quirk('turned_wrong_after_start')    # quirks/turn-again-after-start.py (Android 10)
            if not self.until(lambda s: s.wide == self.on_side, 10, ''):
                self.stop('the screen did not stay turned, so this would be tested upright')
        self.meant_to_run = True

    def turn_back(self):
        """Puts right what a run left that was cut off while the device was turned on its side."""
        kept = Path(self.out, 'turned.json')
        if not kept.exists(): return
        was = disk.read_json(kept)
        if not isinstance(was, dict):
            print(f'    {kept} can not be read: how the screen turns is left as it is now')
            was = {}
        for name, value in was.items(): self.sh(f'settings put system {name} {value}')
        kept.unlink()
        Path(str(kept) + '.bak').unlink(missing_ok=True)
        time.sleep(2)

    def size(self):
        """Its width and height as it was made to be held, (0, 0) when it doesn't say."""
        if not self.made:
            said = re.findall(r'size: (\d+)x(\d+)', self.sh('wm size'))    # the last is the one in use
            self.made = tuple(map(int, said[-1])) if said else (0, 0)
        return self.made

    @contextlib.contextmanager
    def sideways(self, wanted=True):
        """The device turned on its side meanwhile; its own way of turning is put back after."""
        if not wanted: yield; return
        names = 'accelerometer_rotation', 'user_rotation'
        before = ['0' if x == 'null' else x for x in (self.sh(f'settings get system {n}').strip() for n in names)]
        kept = Path(self.out, 'turned.json')
        disk.write_json(kept, dict(zip(names, before)), backup=True)
        if self.look().pkg != self.pkg: self.start()    # a phone's own home screen doesn't turn
        tall = self.look()
        # from how it is turned now: one that turns by itself and lies on its side still has 0 in its settings
        self.sh('settings put system accelerometer_rotation 0')
        self.turned_to = (tall.turned + 1) % 2
        self.sh(f'settings put system user_rotation {self.turned_to}')
        try:
            if not self.until(lambda s: s.wide != tall.wide, 10, ''): raise Stuck('the screen did not turn')
            self.on_side = not tall.wide
            yield
        finally:
            self.on_side = self.turned_to = None
            with self.unstoppable():
                self.turn_back()

    def stop(self, why, s=None, kind=Stuck):
        why = private.hide(why)    # before it is cut for the picture's name
        picture = self.shot('stuck-' + re.sub(r'\W+', '-', why)[:40].strip('-'))
        raise kind(private.hide(f'{why}; on screen: {(s or self.look()).labels()[:40]}'), picture)

    # --- whether it is fit to be tested
    def busy(self):
        """How much of its processor is in use, 0 to 1, over two seconds. 0 when it doesn't say."""
        said = [[int(x) for x in line.split()[1:9]] for line in self.sh('head -1 /proc/stat; sleep 2; head -1 /proc/stat').splitlines() if line.startswith('cpu ')]
        if len(said) < 2: return 0
        spent = [b - a for a, b in zip(*said)]
        return 1 - (spent[3] + spent[4]) / max(1, sum(spent))    # idle, and waiting for the disk

    def unfit(self):
        """Why it should be started again before the next test, or ''."""
        if self.ear.jammed: return f'the device jammed: {self.ear.jammed}'
        try: return self.sluggish() or self.worn_out() or self.without_wifi()
        except Stuck as e: return str(e)

    def sluggish(self):
        """Why its next test would better wait for a restart, or '': Android takes seconds for the simplest question. An
        emulator is often like that for a while before it freezes for good."""
        took = []
        for _ in range(3):
            at = time.time()
            if hangs(self.adb('shell', ASK_ANDROID, timeout=15)): return 'the device jammed: Android itself hangs'
            took.append(time.time() - at)
        return f'the device is slow to answer: {sorted(took)[1]:.0f} s for a simple question' if sorted(took)[1] > SLUGGISH_ANSWER else ''

    def without_wifi(self, secs=20):
        """Why its Wi-Fi is of no use although it is turned on, or ''. 23 Dec: an emulator's own access point can fail as
        it starts, until its next start; the app is on mobile data then, and rightly holds its downloads back."""
        end = time.time() + secs    # after its start it takes a moment to connect
        while True:
            said = self.sh('settings get global wifi_on; ip -4 addr show wlan0 2>&1')
            on, _, there = said.partition('\n')
            if on.strip() != '1' or 'inet ' in there or 'wlan0' not in there or 'does not exist' in there: return ''
            if time.time() > end: return 'its Wi-Fi is on, but not connected'
            self.alive()
            time.sleep(2)

    def worn_out(self):
        """Why a device with no app to run is still at work, or ''. An emulator can wear out after some hours: its own
        services take the whole processor, everything takes ten times as long, and tests fail that should pass."""
        if self.stay: return ''
        self.meant_to_run = False
        self.sh(f'am force-stop {self.pkg}')
        for _ in range(8):    # after an installation or its own start it has a while to do
            busy = self.busy()
            if busy <= AT_REST: return ''
            self.alive()
            time.sleep(3)
        return f'the device is worn out: {busy:.0%} busy with nothing to do'

    # --- reading the screen
    def look(self):
        """The screen now. A device that takes long for several in a row isn't asked on until the test's end."""
        began = time.time()
        shown = self.read_screen()
        while shown.hung:
            self.not_responding(shown)
            shown = self.read_screen()
        if shown.covers: shown = self.uncovered(shown)
        self.slow = self.slow + 1 if time.time() - began > TOO_SLOW else 0
        if self.slow >= SLOW_LOOKS:
            self.slow = 0
            raise Over(f'the device was too slow to tell: {SLOW_LOOKS} looks at the screen in a row took over {TOO_SLOW} s each')
        return shown

    def uncovered(self, shown):
        """The screen once nothing of the system's lies over the app: the shade is closed at once, a notification's
        banner has 8 s to go by itself and is then pushed up, as a person would. What is done is said in the log."""
        shade = any(b[3] - b[1] > shown.H / 2 for b in shown.covers)
        end = time.time() + (0 if shade else 8)
        while shown.covers and time.time() < end:
            time.sleep(1)
            shown = self.read_screen()
        if not shown.covers: return shown
        if shade:
            self.sh('cmd statusbar collapse')
            print('    the notification shade was down over the app: closed')
        else:
            for box in shown.covers:
                x = (box[0] + box[2]) // 2
                self.sh(f'input swipe {x} {box[3] - 8} {x} {max(0, box[1] - 40)} 250')
            print('    a notification lay over the app for 8 s: pushed away')
        time.sleep(1)
        return self.read_screen()

    slow = 0    # how many looks in a row took long
    closed = 0    # how many windows of other apps that hang were closed since the test began

    def named_in_windows(self):
        """The apps that Android has a window about: one isn't responding, or keeps stopping."""
        return re.findall(r'Application (?:Not Responding|Error): ([\w.]+)', self.sh('dumpsys window windows', timeout=20))

    def not_responding(self, s):
        """A window says that something isn't responding, or keeps stopping. It lies over the app, and takes the taps
        meant for it. Another app's is closed. The test app's own is a crash; Android's own means that the device jammed."""
        title = s.hung['alertTitle'].label if 'alertTitle' in s.hung else 'a window says that something is not responding'
        whose = self.named_in_windows()
        print(f"    {title} ({', '.join(dict.fromkeys(whose)) or 'it is not known which'})")
        if self.pkg in whose and not self.ear.jammed:
            self.ear.crashed.append(title)
            raise Over(f'the app crashed or hangs: {title}')
        self.closed += 1
        button = s.hung.get('aerr_close') or s.hung.get('aerr_wait') or s.hung.get('aerr_restart')
        # several of them: it isn't those apps, the device can't keep up
        if not whose or self.closed > 3 or not button or any(re.fullmatch(SYSTEM, w) for w in whose):
            self.ear.jammed = self.ear.jammed or title
            raise Over(f'the device was too slow to tell, it jammed: {title}')
        self.touch(button.x, button.y)
        time.sleep(1)

    def read_screen(self):
        """uiautomator2 keeps Android's reader running on the device and answers many times faster
        than uiautomator, which starts anew for every look; that one is used when uiautomator2 isn't installed."""
        if self.halt and self.halt.is_set(): raise Halted()
        self.alive()
        for _ in range(3):
            if not self.reader: break
            try:
                xml = self.reader.dump_hierarchy()
                if '<node' in xml: return Screen(xml, self.size())
            except Exception as e: print(f'    the fast reader failed ({type(e).__name__}: {e}); it is started again')
            time.sleep(.5)
            self.reader = fast_reader(self.serial)
        said = ''
        for k in range(self.quirk('screen_dump_tries') or 1):    # quirks/screen-dump-tries.py (Android 12)
            said = self.adb('exec-out', 'rm -f /sdcard/u.xml; uiautomator dump ' + ('--compressed ' if k % 2 else '')
                            + '/sdcard/u.xml >/dev/null 2>&1; cat /sdcard/u.xml')
            if '<node' in said: return Screen(said, self.size())
            time.sleep(.7)
            # the fast one had nothing for a moment, as the screen turned (30 Dec): Android lets no other read while that runs
            if self.reader:
                with contextlib.suppress(Exception):
                    xml = self.reader.dump_hierarchy()
                    if '<node' in xml: return Screen(xml, self.size())
        raise Stuck('the screen can not be read: ' + said.strip()[:200])

    def still(self, tries=10):
        """The screen once it stands still."""
        s = self.look()
        if not self.reader: return s    # uiautomator itself waits for a second without changes before it reads
        for _ in range(tries):
            time.sleep(.15)
            now = self.look()
            if now.key() == s.key(): return now
            s = now
        return s

    def until(self, test, secs, what):
        """Waits for what is tested (a function of the screen, or a label); the screen then, or None."""
        ok = (lambda s: s.find(test)) if isinstance(test, str) else test
        end = time.time() + secs
        while True:
            s = self.look()
            if ok(s): return s
            if time.time() > end: return None

    def keyboard_top(self, s):
        """Where a docked keyboard begins, or the bottom of the screen when there is none."""
        if self.reader and not s.keyboard: return s.H
        if 'mInputShown=true' not in self.sh('dumpsys input_method | grep mInputShown'): return s.H
        r = re.search(r'touchable region=SkRegion\((.*)\)', self.sh('dumpsys window InputMethod'))
        tops = [int(b) for a, b, c, d in re.findall(r'\((-?\d+),(-?\d+),(-?\d+),(-?\d+)\)', r[1] if r else '')
                if int(c) - int(a) > s.W * .6 and int(d) - int(b) > s.H * .12]
        return min(tops, default=s.H)

    def hide_keyboard(self):
        if 'mInputShown=true' in self.sh('dumpsys input_method | grep mInputShown'):
            self.press_back(); time.sleep(.8)
        return self.still()

    # --- touching it
    def guard(self, s):
        if s.pkg == 'com.android.systemui':
            # an app that is just starting shows an empty window, and only the status bar has something to read (30 Dec)
            s = self.until(lambda s: s.pkg != 'com.android.systemui', 10, 'the app in front') or s
        if s.pkg not in (self.pkg, *PICKERS, *CHOOSERS): self.stop(f'{s.pkg} is in front, not the test app', s)

    def touch(self, x, y):
        """Taps a place. Through the reader where it can be: the device's own command starts anew for every tap."""
        if self.halt and self.halt.is_set(): raise Halted()
        if self.reader: self.reader.click(x, y)
        else: self.sh(f'input tap {x} {y}')

    def got(self, x, y):
        """Whether Android got a tap there among its last touches, in words. Where it did and nothing came of it, the
        app lost it; where it didn't, the driver's tap never arrived (22 Dec: three such taps in all runs, and no telling)."""
        try: said = self.sh('dumpsys input', timeout=15).partition('RecentQueue')[2]
        except Stuck: said = ''
        touches = re.findall(r'MotionEvent\(.*?pointers=\[0: \((-?[\d.]+), (-?[\d.]+)\)', said)
        if not touches: return 'whether Android got it is not known'
        there = any(abs(float(a) - x) < 2 and abs(float(b) - y) < 2 for a, b in touches)
        return 'Android got it, so the app did nothing with it' if there else 'Android never got it'

    def press_back(self):
        if self.halt and self.halt.is_set(): raise Halted()
        if self.reader: self.reader.press('back')
        else: self.sh('input keyevent 4')

    def xy(self, x, y, pause=.4):
        s = self.look(); self.guard(s); self.touch(x, y); time.sleep(pause)

    def back(self, pause=.8):
        self.guard(self.look()); self.press_back(); time.sleep(pause)

    def swipe_in(self, box, down, part=.5, s=None):
        x = (box[0] + box[2]) // 2; h = box[3] - box[1]
        a, b = box[1] + h * (.5 + part / 2), box[1] + h * (.5 - part / 2)
        if not down: a, b = b, a
        self.sh(f'input swipe {x} {int(a)} {x} {int(b)} 1100'); time.sleep(.4)    # slow: a flung list goes past what is looked for

    def off_the_edge(self, s, t):
        """Scrolls a little further where a tap at the edge of a list did nothing: what has only just come into view can
        lie half under a bar that stays (23 Dec: Browse's orders under its title)."""
        if s.find('^Drag handle$'): return    # pulling at a sheet would close it
        # Android tells the whole button, also what is hidden of it: its middle can be outside the list it is in
        over = lambda b: b[0] <= t.x <= b[2] and t.box[1] < b[3] and t.box[3] > b[1]
        around = [b.box for b in s.nodes if b.on('scrollable') and b.h > s.H * .25 and over(b.box)]
        if not around: return
        box = min(around, key=lambda b: (b[2] - b[0]) * (b[3] - b[1])); edge = (box[3] - box[1]) * .2
        if t.y < box[1] + edge: self.swipe_in(box, False, .2)
        elif t.y > box[3] - edge: self.swipe_in(box, True, .2)

    def reveal(self, rx, i=0, test=None):
        """The element with this label, scrolled into view in whichever list holds it; None when it is nowhere."""
        get = test or (lambda s: s.find(rx, i))
        s = self.still(); n = get(s)
        if n: return s, n
        if self.keyboard_top(s) < s.H:
            # it may be under the keyboard, which can leave no list to look through at all (24 Dec, held sideways). And a
            # slow swipe that begins on a key types it: 23 Dec, "555" and "GT GT GT" in the search
            s = self.hide_keyboard(); n = get(s)
            if n: return s, n
        boxes = s.lists()[:3]
        # a swipe that begins on a bar over the list's end doesn't move the list (24 Dec: choosing books, held sideways)
        for box in [(*b.box[:3], min(b.box[3], s.floor(b))) for b in boxes]:
            # further down first; pulling down on a sheet would close it
            for down in (True,) if s.find('^Drag handle$') else (True, False):
                for _ in range(25):
                    before = s.key(); self.guard(s); self.swipe_in(box, down); s = self.still(3); n = get(s)
                    if n: return s, n
                    if s.key() == before: break
        return s, None

    def tap(self, rx, i=0, expect=None, secs=10, must=True):
        """Taps the element with this label. expect: what must come (a label, or a test of the screen)."""
        ok = (lambda s: s.find(expect)) if isinstance(expect, str) else expect
        for attempt in range(3):
            s, n = self.reveal(rx, i)
            if not n:
                if must: self.stop(f'nothing here is called {rx}', s)
                return False
            t = n.target()
            if not t.a.get('enabled') == 'true':
                if attempt < 2: time.sleep(1.5); continue
                if must: self.stop(f'{rx} is there but greyed out', s)
                return False
            # where it shows: the middle of a button half out of its list was on the button under it (24 Dec, a low dialog)
            x, y = t.seen(s.floor(t))
            if y >= self.keyboard_top(s): self.hide_keyboard(); continue
            self.guard(s); self.touch(x, y); time.sleep(.3)
            if not ok: return True
            if self.until(ok, secs, expect): return True
            print(f'    nothing came of the tap on {rx} at {x}, {y}: it was at {t.box}, on a screen of {s.W} x {s.H}; {self.got(x, y)}', flush=True)
            if self.still().key() != s.key(): break    # something else came: a second tap could do anything
            self.off_the_edge(s, t)
        if must: self.stop(f'tapped {rx}, but {expect if isinstance(expect, str) else "what should come"} did not come')
        return False

    def fill(self, label, value, secret=False):
        """Types value in the field with this label, only once that field has the focus, and reads it back."""
        if secret: private.know(value)
        for _ in range(3):
            s, f = self.reveal(label, test=lambda s: s.field(label))
            if not f: self.stop(f'no field called {label}', s)
            if f.y >= self.keyboard_top(s): self.hide_keyboard(); continue
            self.guard(s); self.touch(f.box[0] + f.w // 2, f.y)
            if not self.until(lambda s: (s.field(label) or f).on('focused'), 6, label): continue
            time.sleep(.5)
            s = self.look(); shown = s.field(label)
            if not shown: self.stop(f'the keyboard covers the field {label} that is typed in', s)
            # a busy device loses key presses: what was in the field is deleted until it is empty, and read back. Text
            # that deleting doesn't change is a hint shown in an empty field
            for _ in range(4):
                was = shown.text
                if not was: break
                self.sh('input keyevent 123; input keyevent ' + ' '.join(['67'] * (len(was) + 2))); time.sleep(.3)
                shown = self.still().field(label) or shown
                if shown.text == was: break
            self.sh("input text '" + value.replace('%', '%%').replace(' ', '%s') + "'"); time.sleep(.5)
            got = (self.still().field(label) or f).text
            if (len(got) == len(value)) if secret else (got == value): return self.hide_keyboard()
        self.stop(f'the field {label} does not take what is typed')

    # --- finding the way
    def go(self, goal, steps, limit=40):
        """steps: (name, what is recognised, what to do), the first that fits is done; until goal is recognised."""
        fits = lambda t, s: bool(s.find(t)) if isinstance(t, str) else bool(t(s))
        last, same, unknown, been = None, 0, 0, {}
        for _ in range(limit):
            s = self.still()
            if fits(goal, s): return s
            step = next((x for x in steps if fits(x[1], s)), None)
            if not step:
                unknown += 1
                if unknown > 12: self.stop('an unknown screen', s)
                time.sleep(1); continue
            unknown = 0
            here = (step[0], tuple(s.labels()))
            same = same + 1 if here == last else 0
            if same >= 3: self.stop(f'"{step[0]}" changes nothing', s)
            been[here] = been.get(here, 0) + 1
            if been[here] > 5: self.stop(f'it goes in circles, always back to "{step[0]}"', s)
            last = here; print('    ·', step[0], flush=True)
            try: step[2]()
            except Over: raise
            except Stuck:
                if fits(step[1], self.still()): raise
                print('      it moved on by itself meanwhile')
        self.stop('the way there is too long')

    # --- what an app's own class can do better
    def where(self):
        """The screen shown, in words."""
        s = self.look()
        return f'{s.pkg}: ' + (', '.join(s.labels()[:6]) or 'no words on it')

    def to_start(self):
        """From wherever it is to where tests begin."""

    def begin(self):
        """Before each test."""
        self.boot = self.since = ''    # the last test's say nothing of this one, should the device be gone before it begins
        self.close_crash()
        self.from_now()
        self.closed = 0
        self.in_steps = True
        self.boot = self.boot_id()

    def from_now(self):
        """What the app did before says nothing of what comes now."""
        self.sh('logcat -c')    # in a shell, as everywhere: "adb logcat" waits for a device that is gone, and waits
        # some devices refuse that and keep what earlier tests left there: nothing from before this moment is read
        self.since = self.sh("date +'%m-%d %H:%M:%S.000'").strip()
        self.ear.clear()

    def close_crash(self):
        """Takes away Android's window that says the app crashed. It stays until somebody does, and lies over every
        test after that one."""
        for again in range(4):
            shown = self.read_screen()
            if not shown.hung or self.pkg not in self.named_in_windows(): return
            button = shown.hung.get('aerr_close') or shown.hung.get('aerr_restart')
            if again and button: self.touch(button.x, button.y); time.sleep(1)    # then the gentle way didn't help
            self.sh(f'am force-stop {self.pkg}; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS')
            time.sleep(1)
        raise Stuck("Android's window that says the app crashed can't be closed")

    def opens_again(self):
        """After a crash: whether the app can be opened, and stays open. '' if so, or why the next tests make no sense."""
        why = ''
        for _ in range(2):
            try:
                self.close_crash()
                self.sh(f'am force-stop {self.pkg}')    # an app can have a crash page of its own, which would be in front
                self.from_now()
                Dev.start(self)    # that it is in front is enough: which page it opens is for the tests
                self.pause(5)
                if self.crashes(): why = f'the app crashes when it is opened: {self.crashes()[0]}'
                elif not self.sh(f'pidof {self.pkg}').strip(): why = 'the app ends by itself when it is opened'
                else: return ''
            except Halted: return ''
            except Stuck as e: why = f'after it crashed the app does not open any more: {e}'
        return why

    def end(self):
        """After each test: what it took away from around the app is put back (see around.py)."""
        for name, put_back in list(self.at_end.items()):
            del self.at_end[name]
            try: put_back()
            except Exception as e: print(f'    {name} was not put back: {type(e).__name__}: {e}')

    boot = ''    # tells one start of the device from another
    since = ''    # when the test began, on the device's clock; '' as long as it hasn't

    def boot_id(self): return self.sh('cat /proc/sys/kernel/random/boot_id').strip()

    def lost(self):
        """Whether the device went away or started anew during the test: what is seen then says nothing of the app."""
        try: now = self.boot_id() if self.boot else ''
        except Stuck as e: return str(e)
        if now == self.boot: return ''
        return 'the device was restarted during the test' if now else 'the device does not answer'

    # --- results
    def check(self, name, ok, why=''):
        """Writes down whether the app does as it should, with a picture."""
        self.add(str(name), 'PASS' if ok else 'FAIL', '' if ok else str(why))
        return ok

    def add(self, name, result, why='', picture=None):
        """result: PASS; FAIL, the app did wrong; STUCK, the test could not get on, which says nothing of the app."""
        lost = '' if result == 'PASS' else self.lost()
        if lost and result == 'FAIL': raise Stuck(lost)
        name, why = private.hide(name), private.hide(lost or why + ('' if result == 'PASS' else self.complaints()))
        step, test = (self.test.at, self.test.name) if self.test else (0, 'check')
        words = re.sub(r'\W+', '-', name)[:50].strip('-')
        try: picture = picture or self.shot(f"{re.sub(r'[^-.A-Za-z0-9]+', '-', test).strip('-')}-{step:02}-{'' if result == 'PASS' else result + '-'}{words}")
        except Stuck: picture = ''    # it doesn't even answer to that
        check = {'step': step, 'check': name, 'result': result, 'why': why, 'picture': picture}
        self.checks.append(check)
        print(f'{result} {name}' + (f': {why}' if why else ''))
        self.on_check(check)

    def crashes(self):
        """What the device's log says of the app crashing, hanging, or ending in native code, since the test began."""
        if not self.since: return list(self.ear.crashed)    # the device went before the test began (23 Dec)
        app = re.escape(self.pkg)
        try: found = re.findall(rf'(?:Process: {app}|ANR in {app}|>>> {app} <<<).*', self.sh(f"logcat -d -T '{self.since}'"))
        except Stuck: found = []
        return found or list(self.ear.crashed)    # the device's own log is short: a busy one has pushed it out
