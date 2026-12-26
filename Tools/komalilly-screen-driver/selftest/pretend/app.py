# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The pretend app of the made-up project for selftest/test_pretend.py: a device with no device behind it, and steps
that only take time, fail once or hang once. What a step leaves behind (that it ran once) lies in the device's out
folder, so each run in a fresh folder starts anew."""
import contextlib
import sys
import time
from pathlib import Path

from driver.kit import App as Kit, Stuck, step

Halted = sys.modules['driver.droid'].Halted    # a pretend device has to stop as a real one does


# what each pretend device says of itself, so that quirks are chosen by traits without a real device (21 Dec):
# fast is an Android 17 emulator, slow an Android 10 Motorola phone, hang an Android 8 emulator
TRAITS = {'fast': {'ro.build.version.release': '17', 'ro.product.manufacturer': 'Google', 'ro.kernel.qemu': '1'},
          'slow': {'ro.build.version.release': '10', 'ro.product.manufacturer': 'motorola'},
          'hang': {'ro.build.version.release': '8.1.0', 'ro.product.manufacturer': 'Google', 'ro.kernel.qemu': '1'}}


class Screen:
    W, H = 1, 2


class Ear:
    jammed = ''


class App(Kit):
    def __init__(self, serial, pkg, out, stop, project):
        self.serial, self.pkg, self.out, self.halt, self.project = serial, pkg, out, stop, project
        self.checks, self.test, self.on_check, self.stay = [], None, None, False

    ear = Ear()
    at_end, lines, card = {}, {}, None
    boot = 'pretend'    # begun, as a real one is: '' is a device that went before the test began
    step_ends, patient, due = None, False, None

    def look(self): return Screen()
    def end(self): pass
    def expect(self, *said): pass
    def begin(self): pass
    def lost(self): return ''
    def crashes(self): return []
    def sh(self, command):
        if command.startswith('getprop '): return TRAITS.get(self.serial, {}).get(command.split()[1], '')
        if command.startswith('dumpsys package'): return 'versionName=1.0 lastUpdateTime=2026-01-01 10:00:00'
        return 'package:' if 'pm path' in command else ''

    @contextlib.contextmanager
    def unstoppable(self):    # as a real one: what puts things back is done, also after the run was stopped
        halt, self.halt = self.halt, None
        try: yield
        finally: self.halt = halt

    @contextlib.contextmanager
    def sideways(self, wide): yield

    def stop(self, why): raise Stuck(why)

    def alive(self):
        Path(self.out, 'alive').touch()
        if self.step_ends and time.time() > self.step_ends:
            self.step_ends = None
            self.stop('this step took too long')
        if self.halt and self.halt.is_set(): raise Halted()

    def add(self, name, result, why='', picture=None):
        check = {'step': self.test.at, 'check': name, 'result': result, 'why': str(why), 'picture': ''}
        self.checks.append(check)
        self.on_check(check)


def first_time(d, name):
    """Whether this step runs for the first time on this device in this run."""
    mark = Path(d.out, name)
    first = not mark.exists()
    mark.touch()
    return first


@step('flaky')
def flaky(d, _):
    first = first_time(d, 'flaky')
    d.alive()
    return not first, 'the first time'


@step('wrong state')
def wrong_state(d, _):
    """Stuck on the device called hang, until somebody puts it right (a file called right in its folder)."""
    d.alive()
    if d.serial == 'hang' and not Path(d.out, 'right').exists(): raise Stuck(f'signed in to another server, {int(time.time()) % 60} s')


@step('slow')
def slow(d, seconds):
    quarters = int(seconds) * 4 * (6 if d.serial == 'slow' else 1)
    for _ in range(quarters):
        d.alive()
        time.sleep(.25)


@step('mark')
def mark(d, name):
    """Writes down that it was done, in the device's folder: for what a run does again and what it doesn't."""
    d.alive()
    with open(Path(d.out, 'marks'), 'a', encoding='utf8') as f: f.write(f'{name}\n')
    return True, ''


@step('hang once')
def hang(d, _):
    if first_time(d, 'once') and d.serial == 'hang': time.sleep(999)    # no sign of life: the run starts it again


@step('quirk')
def quirk(d, _):
    """What the device's quirk packages do for the hook "greet", written down in its folder (quirk-greet) for the
    self-test. Named as it is: a core is checked for the hooks it asks by their names in its code."""
    Path(d.out, 'quirk-greet').write_text(repr(d.quirk('greet')), encoding='utf8')


@step('endless')
def endless(d, _):
    while True:
        d.alive()
        time.sleep(.2)
