# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""One test on one device: its steps, one after the other, and its part of the results."""
import os
import re
import sys
import time
import traceback
from pathlib import Path

from driver import health, modules, onward, private
from driver.droid import Halted, Stuck
from running.history import usual
from driver.home import HOME
from driver.valid import WORDS, load

SPEAKS = {'tests': 1}    # frame.py: run_test(job, device, given, trouble) and what it hands back


def longest_wait(line):
    """How long a step says itself that it may take: what it waits for, also in the steps inside it."""
    if isinstance(line, dict): return max([float(v) for k, v in line.items() if k in ('within', 'wait') and isinstance(v, (int, float))] + [longest_wait(v) for v in line.values()], default=0)
    return sum(longest_wait(x) for x in line) if isinstance(line, list) else 0


class Test:
    def __init__(self, job, device, given):
        self.path, self.d, self.test = Path(job.file), device, job.test()
        self.name = job.name
        self.had = getattr(job, 'so_far', None) or {}    # of a test that goes on where it was cut off (driver/onward.py)
        self.kept = {**(self.had.get('kept') or {}), **job.kept}    # by "save as"
        self.done = set(self.had.get('done', []))    # the steps it is through with
        # the nearest counts: this variation's, the command line's (--set), the test file's, then the environment
        self.values = {**(self.test.get('values') or {}), **given, **job.values, **self.kept}
        private.written(self.test.get('steps')); private.written(self.test.get('afterwards'))
        private.know_values(self.values)
        self.at = 0    # the number of the step it is at, counted in the test file itself
        self.told = []    # its steps as they were begun
        self.took = {}    # the seconds of each
        self.usual = usual(Path(device.out).parent, job.name)    # what they mostly were
        device.test = self

    def file(self, name):
        return str((self.d.project.folder / name).resolve())

    def value(self, x):
        """x with ${names} filled in: from the test, then from the environment."""
        if isinstance(x, list): return [self.value(i) for i in x]
        if isinstance(x, dict): return {k: self.value(v) for k, v in x.items()}
        if not isinstance(x, str): return x

        def put(m):
            name, _, otherwise = m[1].partition(':-')
            found = self.values.get(name, os.environ.get(name, otherwise if ':-' in m[1] else None))
            if found is None: raise Stuck(f'{name} is not set: give it in the environment (see README.md)')
            return str(self.value(found))
        return re.sub(r'\$\{([^}]+)\}', put, x)

    def run_from(self, first):
        """Its steps from number first on, but for those that were done already; of the ones left out only the values are
        taken. In a test whose steps stand by themselves those marked "every time" are done in any case."""
        alone, tell = onward.stands(self.test), getattr(self.d, 'on_step', None)
        for self.at, line in enumerate(self.test['steps'], 1):
            if self.at >= first and self.at not in self.done or alone and onward.always(line):
                began, step = time.time(), f'{self.at}. {line if isinstance(line, str) else next(iter(line))}'
                self.d.expect(self.usual.get(step), longest_wait(line))
                self.one(line)
                self.took[step] = round(time.time() - began)
                self.done.add(self.at)
                if alone and tell: tell(self)
            elif isinstance(line, dict) and 'run' in line: self.include(line['run'], only_values=True)

    def include(self, name, only_values=False):
        before, self.path = self.path, self.path.parent / name    # files it names are beside it
        # back to the test's own place also when a step in it stops the test (19 Dec): its "afterwards" read
        # "parts/signed-in.yaml" from inside parts/ before
        try:
            test = load(self.path)
            for k, v in (test.get('values') or {}).items(): self.values.setdefault(k, v)
            private.written(test.get('steps')); private.know_values(test.get('values'))
            for line in test['steps']:
                if not only_values: self.one(line)
                elif isinstance(line, dict) and 'run' in line: self.include(line['run'], only_values=True)
        finally:
            self.path = before

    def run(self, lines):
        for line in lines: self.one(line)

    def one(self, line):
        line = {line: None} if isinstance(line, str) else dict(line)
        name = next(iter(line))
        given = line.pop(name)
        words = {w: line.pop(w, None) for w in WORDS}
        # as written in the test: a password is never printed, only its name
        self.told.append(f'{time.strftime("%H:%M:%S")} {self.at}. {name}' + (f': {given}' if given is not None else ''))
        print(self.told[-1])
        options = {k.replace(' ', '_'): v if k in ('do', 'when') else self.value(v) for k, v in line.items()}
        waits = [float(x) for x in (options.get('within'), given if name == 'wait' else 0) if isinstance(x, (int, float))]
        self.d.step_ends = time.time() + max(STEP, *(2 * x for x in waits), 0) if name not in ('run', 'repeat') else None
        result = modules.find(name)(self.d, self.value(given), **options)
        if isinstance(result, tuple):
            if not words['optional']: self.d.check(words['check'] or (name if given in (None, True) else f'{name} {self.value(given)}'), *result)
        elif words['save as']:
            self.kept[words['save as']] = self.values[words['save as']] = result
            private.know_values({words['save as']: result})


def run_test(job, device, given, trouble=None):
    """Runs one test file; its part of the results (see README.md, "Results"). trouble: why it can't even begin."""
    with modules.in_use:
        modules.used.clear()
        return {**steps_of(job, device, given, trouble), 'modules': dict(modules.used)}


def in_the_driver(e):
    """Whether an error came from the driver's own code, not from a module's or a project's: by the last place in it
    that is one of these."""
    core = Path(__file__).resolve().parent.parent
    for f in reversed(traceback.extract_tb(e.__traceback__)):
        place = Path(f.filename).resolve()
        if not place.is_relative_to(HOME) and not place.is_relative_to(core): continue    # Python's own, or a package's
        return place.is_relative_to(core) and place.relative_to(core).parts[0] in ('driver', 'parts')
    return False


def whether_it_crashed(device):
    """Checks that the app did not crash; what the device's log says of it, when it did. 23 Dec: a device that has gone
    has no log to ask, and that passed as if it had been asked: it can't be told then, which is not the app's doing."""
    crashes = device.crashes()
    lost = device.lost() or ('' if getattr(device, 'boot', True) else 'the device went before the test began')
    if not lost:
        device.check(onward.CRASHED, not crashes, crashes[:3])
        return crashes
    if crashes: print(f'    before the device went its log said: {crashes[0]}')
    # said once: a test that got no further has the same reason already
    if any(c['result'] == 'STUCK' for c in device.checks): print(f'    whether the app crashed can not be told: {lost}')
    else: device.add(onward.CRASHED, 'STUCK', lost)
    return []


def steps_of(job, device, given, trouble):
    t = Test(job, device, given)
    result = {'test': t.test['name'], 'name': job.name, **job.told(), 'passed': False, 'stopped': False, 'step': 0, 'seconds': 0,
              'kept': t.kept, 'took': t.took, 'checks': []}
    device.checks = result['checks']
    print(f"\n## {t.test['name']}")
    started = time.time()

    def part(steps):
        try: return steps()
        except Halted: result['stopped'] = True; return
        except Stuck as e: why, picture = str(e), e.picture
        except (Exception, SystemExit) as e:    # also what a module's step does wrong
            traceback.print_exc(file=sys.stdout)
            why, picture = f'{type(e).__name__}: {e}', None
            if in_the_driver(e): result['driver_error'] = why    # for a core on trial (running/trial.py)
        with device.unstoppable():
            # a crash is why it got no further, then, and that is the app's
            if not device.crashes(): device.add('could get on with the test', 'STUCK', why, picture)

    def all_steps():
        device.begin()
        modules.around('before', device)
        if trouble: raise trouble
        t.run_from(job.first)
    part(all_steps)
    of_steps = len(result['checks'])
    device.due, device.in_steps = None, False    # the rest isn't measured, and done in any case
    # where to start it again: the first check that didn't pass, or how far it came
    result['step'] = next((c['step'] for c in result['checks'] if c['result'] != 'PASS'), t.at)
    with device.unstoppable():
        crashes = whether_it_crashed(device)
        # before what comes afterwards, and the next test: both would only meet the window that says so
        result['app_gone'] = device.opens_again() if crashes else ''
        after = t.test.get('afterwards') or []
        # on one that hangs each of these would wait to its end; it is started again, and does the test and these once more
        if after and any('too slow to tell' in c['why'] for c in result['checks']) and not health.answers(device.serial):
            print('    the device does not answer: what comes afterwards is left out')
        else: part(lambda: t.run(after))
    with device.unstoppable():
        modules.around('after', device)
        device.end()
    if onward.stands(t.test):    # what it needs to go on from here, and what it brought before
        had = t.had.get('checks', [])
        result.update(checks=[*had, *result['checks']], of_steps=len(had) + of_steps, done=sorted(t.done), marks=onward.marks(t.test['steps']),
                      took={**(t.had.get('took') or {}), **t.took})
    result['passed'] = not result['stopped'] and all(c['result'] == 'PASS' for c in result['checks'])
    result['seconds'] = round(time.time() - started)
    print(f"== {'passed' if result['passed'] else 'did not pass'}: {t.test['name']}, {result['seconds']} s")
    return result


STEP = 300    # seconds a step may take, or twice what it says itself with "within"
