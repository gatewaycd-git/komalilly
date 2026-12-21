# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md."""
import argparse
import inspect
import json
import multiprocessing
import multiprocessing.connection
import os
import re
import subprocess
import sys
import tempfile
import threading
import time
import traceback
import types
from dataclasses import replace
from pathlib import Path

import yaml

from driver import cases, core, disk, health, inventory, modules, project, report, sanity, steps
from driver.cases import SECRET
from driver.droid import TOO_SLOW, Halted, Stuck
from driver.history import History, usual
from driver.home import CORE, HOME
from driver.lists import Job, Lists
from driver.remedies import ToDo, line
from driver.valid import WORDS, load, mistakes, needs

HERE = HOME    # the driver's own folder, also when this runs from a snapshot of its code (driver/core.py)
LATER = 'later.json'    # in out: tests put off, see put_off()
FIXES = 'fixed.jsonl'    # in out: what --fixed told a run that is going on


def longest_wait(line):
    """How long a step says itself that it may take: what it waits for, also in the steps inside it."""
    if isinstance(line, dict): return max([float(v) for k, v in line.items() if k in ('within', 'wait') and isinstance(v, (int, float))] + [longest_wait(v) for v in line.values()], default=0)
    return sum(longest_wait(x) for x in line) if isinstance(line, list) else 0


class Test:
    def __init__(self, job, device, given):
        self.path, self.d, self.test = Path(job.file), device, job.test()
        self.name = job.name
        self.kept = dict(job.kept)    # by "save as"
        # the nearest counts: this variation's, the command line's (--set), the test file's, then the environment
        self.values = {**(self.test.get('values') or {}), **given, **job.values, **job.kept}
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
        """Its steps from number first on; of those before it only the values are taken."""
        for self.at, line in enumerate(self.test['steps'], 1):
            if self.at >= first:
                began, step = time.time(), f'{self.at}. {line if isinstance(line, str) else next(iter(line))}'
                self.d.expect(self.usual.get(step), longest_wait(line))
                self.one(line)
                self.took[step] = round(time.time() - began)
            elif isinstance(line, dict) and 'run' in line: self.include(line['run'], only_values=True)

    def include(self, name, only_values=False):
        before, self.path = self.path, self.path.parent / name    # files it names are beside it
        # back to the test's own place also when a step in it stops the test (19 Dec): its "afterwards" read
        # "parts/signed-in.yaml" from inside parts/ before
        try:
            test = load(self.path)
            for k, v in (test.get('values') or {}).items(): self.values.setdefault(k, v)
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
            if not words['optional']: self.d.check(words['check'] or f'{name} {self.value(given)}', *result)
        elif words['save as']: self.kept[words['save as']] = self.values[words['save as']] = result


def run_test(job, device, given, trouble=None):
    """Runs one test file; its part of the results (see README.md, "Results"). trouble: why it can't even begin."""
    with modules.in_use:
        modules.used.clear()
        return {**steps_of(job, device, given, trouble), 'modules': dict(modules.used)}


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
        with device.unstoppable():
            # a crash is why it got no further, then, and that is the app's
            if not device.crashes(): device.add('could get on with the test', 'STUCK', why, picture)

    def all_steps():
        device.begin()
        modules.around('before', device)
        if trouble: raise trouble
        t.run_from(job.first)
    part(all_steps)
    device.due, device.in_steps = None, False    # the rest isn't measured, and done in any case
    # where to start it again: the first check that didn't pass, or how far it came
    result['step'] = next((c['step'] for c in result['checks'] if c['result'] != 'PASS'), t.at)
    with device.unstoppable():
        crashes = device.crashes()
        device.check('the app did not crash', not crashes, crashes[:3])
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
    result['passed'] = not result['stopped'] and all(c['result'] == 'PASS' for c in result['checks'])
    result['seconds'] = round(time.time() - started)
    print(f"== {'passed' if result['passed'] else 'did not pass'}: {t.test['name']}, {result['seconds']} s")
    return result


# --- the devices, each in a process of its own


REST = 1200    # seconds after an emulator's restart in which it isn't restarted again for being worn out
STEP = 300    # seconds a step may take, or twice what it says itself with "within"
MOST_RECHECKS = 6
QUIET = 240    # seconds without a sign from a device's process before it counts as hanging; no step is that quiet


def stop_with_run(stop):
    """When the run is ended from outside, its devices stop too, and put back what a test says under "afterwards"."""
    multiprocessing.parent_process().join()
    stop.set()


def left_alone(out):
    """Waits until the processes of a run that was cut off are through with this device."""
    sign = out / 'alive'
    for _ in range(90):
        if not sign.exists() or time.time() - sign.stat().st_mtime > 4: return
        time.sleep(1)


def get_ready(its, serial, out, stop, options, restart=False, say=print):
    """The device, once it answers, has the app, and is quick enough to be tested. say: what somebody has to do, now."""
    alive = (out / 'alive').touch
    try: restarted = health.ready(serial, alive, options['restart'], options['autopilot'], out / 'emulator.json')
    except health.Moved as moved:    # a phone on Wi-Fi that adb found again by another name: it is the same phone
        print(f'    the device answers as {moved.serial} now', flush=True)
        serial = moved.serial
        restarted = health.ready(serial, alive, options['restart'], options['autopilot'], out / 'emulator.json')
    if restarted: restart = False    # it was just now
    may_restart = options['restart'] and serial.startswith('emulator-')
    for once_more in (True, False):
        # before anything else: on a device that jammed nothing else comes to an end
        if restart and may_restart: health.restart(serial, alive, out / 'emulator.json')
        try:
            if options['install']: install(serial, alive, say)
            options['install'] = False    # not again after a later restart
            device = its.app(serial, options['app'] or its.app_id(), str(out), stop, its)
            device.stay = options['stay']
            if 'package:' not in device.sh(f'pm path {device.pkg}'):
                # mended first (19 Dec, the owner: try to fix it before telling): an emulator that crashed while the app
                # was put on it, or a test that took it off, is left without it. Put back with the "install" command, its
                # data kept where Android kept it; on somebody's phone only a person may do that. Which devices are
                # the driver's own: those in the "emulators" group of devices.yaml, as people wrote it down, not a
                # guess from the serial (19 Dec, the owner: "how does it know if it's mine or not")
                its_own = inventory.Devices(its.folder).in_group(serial, 'emulators')
                if not (its_own and os.environ.get('SCREEN_DRIVER_INSTALL')):
                    raise Stuck(f'{device.pkg} is not installed on this device')
                print(f'    {device.pkg} is not installed here: it is put on again')
                install(serial, alive, say)
                if 'package:' not in device.sh(f'pm path {device.pkg}'):
                    raise Stuck(f'{device.pkg} is not installed on this device, also after it was put on again')
            took = []
            for _ in range(3):
                began = time.time()
                device.look()
                took.append(time.time() - began)
            if min(took) <= TOO_SLOW: break
            print(f'    a look at the screen takes {min(took):.0f} s')
        except Stuck as e:
            if not (once_more and may_restart and re.search('too slow to tell|can not be read', str(e))): raise
            print(f'    {e}')
        restart = True
    return device


# what a device puts in front while an app is installed, and waits for an answer to: Android's installer, Play Protect
ASKS = re.compile(r'packageinstaller|com\.android\.vending|PlayProtect|\.gms/.*[Vv]erif')


def install(serial, alive, say=print):
    """Puts the newest version of the app on the device, with the command under "install" in devices.yaml. When the
    device asks somebody about it meanwhile (Play Protect: "Send app for a security check?"), say() says so, once: the
    install waits for that answer, and nothing here may give it."""
    asked, looked = [], [0.0]

    def watching():
        alive()
        if asked or time.monotonic() - looked[0] < 4: return
        looked[0] = time.monotonic()
        front = asking(serial)
        if front:
            asked.append(front)
            say(f'the device asks about the install ({front}): answer it on the device. The install waits for it, 200 s at most')
    done = health.within(os.environ['SCREEN_DRIVER_INSTALL'].replace('{serial}', quoted(serial)), 200, watching)
    if not done:
        if asked: raise Stuck(f'the app was not installed: the device asked about it ({asked[0]}), and in 200 s nobody answered')
        raise Stuck('the device was too slow to tell: the app was not installed after 200 s')
    if done[0]: raise Stuck(f'the app could not be installed: {done[1].strip()[-300:]}' + (f' (the device had asked about it: {asked[0]})' if asked else ''))


def asking(serial):
    """What the device has in front that asks about an install, as its window's name; '' when nothing does, or it can't tell."""
    try: said = subprocess.run([health.ADB, '-s', serial, 'shell', 'dumpsys window | grep -E "mCurrentFocus|mFocusedWindow"'],
                               capture_output=True, text=True, encoding='utf8', errors='replace', timeout=8).stdout
    except (OSError, subprocess.TimeoutExpired): return ''    # busy installing: the next look
    found = next((w for w in re.findall(r'\{[^}]*\s(\S+/\S+|\S+)\}', said) if ASKS.search(w)), '')
    return found


def quoted(serial):
    """A serial for a command line: in quotes when it has a space in it, as a phone on Wi-Fi can."""
    return f'"{serial}"' if re.search(r'[\s()&|<>^]', serial) else serial


def put_off(out):
    """The tests that failed on two devices and have no fix: the others do them last, and what may pass first."""
    return disk.read_json(Path(out, LATER), [])    # none yet: their turn is only a little sooner


def build(device):
    """['build 1a2b3c4d']: the same on every device with the same app, whenever it was installed there."""
    path = device.sh(f'pm path {device.pkg}').partition('package:')[2].split()
    made = device.sh(f'md5sum "{path[0]}"').split() if path else []
    return ['build ' + made[0][:8]] if made and len(made[0]) == 32 else []


def trouble_of(device, result):
    """Why a test that didn't pass says nothing of the app: the device's fault. None otherwise."""
    if device.ear.jammed or any('too slow to tell' in c['why'] for c in result['checks']): return 'the device was too slow'
    lost = device.lost()
    if lost: return lost
    return None if health.answers(device.serial) else 'the device did not answer'


def work(name, start, shared, to_run):
    """One device's tests. Everything goes to to_run as it happens. start: serial, jobs, options, and whether its
    process ended before and this goes on from there; how many fixes each test had."""
    serial, jobs, options, again, fixed = start
    turn, holder, stop = shared
    out = Path(options['out'], name)
    out.mkdir(parents=True, exist_ok=True)
    if options['cut_off']: left_alone(out)
    if not again:
        for old in out.glob('*.png'): old.unlink()    # the last run's pictures
    sys.stdout = sys.stderr = open(out / 'log.txt', 'a' if again else 'w', encoding='utf8', buffering=1)
    about = {'device': name, 'serial': serial, 'android': '', 'screen': '', 'app': ''}
    threading.Thread(target=stop_with_run, args=(stop,), daemon=True).start()

    def send(point):
        point = json.loads(json.dumps(point, default=str))    # a module's step can keep anything
        try: to_run.send(point)
        except OSError: stop.set()    # the run is gone: nobody listens

    def tell(event, **more): send({'event': event, 'at': time.strftime('%H:%M:%S'), **about, **more})

    def now_at(d):
        """The device as get_ready() gave it; when it answers by another name now, that is its name from here on."""
        nonlocal serial
        if d.serial != serial:
            tell('moved', serial=d.serial, was=serial)
            serial = about['serial'] = d.serial
        return d

    def asks_somebody(why):    # in the device's log, and the run's record: the run prints it, watch-out has it in red
        print(f'    {why}', flush=True)
        tell('asks', why=why)
    # counted from what the run had read as it started this: what came in between is news here, too
    news = lambda: len(fixes_in(options['out'])) > options['read']
    finished, why = False, ''
    failed = {job.name: (job, those) for job, those in options['failed']}    # what did not pass, and {module: version} of what it used
    rested = -REST    # when its emulator was last restarted for being worn out
    try:
        its = project.Project(options['project'])
        device = now_at(get_ready(its, serial, out, stop, options, restart=options['jammed'], say=asks_somebody))
        for said in modules.join(device): tell('module', why=said)    # each module's joins(): a Stuck there and the device can't be in the run
        shown = device.look()
        about.update(android=device.sh('getprop ro.build.version.release').strip(), screen=f'{shown.W} x {shown.H}',
                     app=' '.join(re.findall(r'(?:versionName|lastUpdateTime)=(\S+(?: \S+)?)', device.sh(f'dumpsys package {device.pkg}'))[:2] + build(device)))

        def point(check):
            if check['result'] != 'PASS': cases.keep(device, check)
            if options['fast'] and check['result'] != 'PASS': stop.set()
            send({'at': time.strftime('%H:%M:%S'), **about, 'test': device.test.name, 'fix': fixed.get(device.test.name, 0), **check})
        device.on_check = point

        def turned(job):
            """Does the test, with the device on its side if that is wanted."""
            try:
                with device.sideways(job.sideways):
                    shown = device.look()
                    about['screen'] = f'{shown.W} x {shown.H}'
                    return run_test(job, device, options['given'])
            except Stuck as trouble: return run_test(job, device, options['given'], trouble)    # this test is stuck, not the device
            except Halted: return {'test': job.title(), 'name': job.name, **job.told(), 'passed': False, 'stopped': True, 'step': 1, 'seconds': 0, 'kept': {}, 'took': {}, 'checks': [], 'modules': {}}

        def one(job):
            nonlocal device, rested
            # looked at before it can spoil a test. Not twice in a row: where a restart didn't help another one won't
            worn = device.unfit() if options['restart'] and serial.startswith('emulator-') and time.monotonic() - rested > REST else ''
            if worn:
                tell('again', why=worn, gave_up=False)
                device = now_at(get_ready(its, serial, out, stop, options, restart=True))
                for said in modules.join(device): tell('module', why=said)    # started again: what a module set may be gone
                device.on_check = point
                rested = time.monotonic()
            tell('begins', test=job.name, steps=len(job.test()['steps']), core=CORE, modules={file.stem: version for file, version in modules.ids.items()})
            given_up = options.get('given_up', {})    # see Worker.again()
            if job.name in given_up: wrong = [f'the tool itself hung or ended twice in this test: {given_up[job.name]}']
            else: wrong = mistakes(job.file, its, {*options['given'], *job.values, *job.kept})
            # it can't be done, which is nobody else's business
            result = run_test(job, device, options['given'], Stuck('; '.join(wrong))) if wrong else turned(job)
            if wrong: result['modules'] = modules.wanted(needs(job.file, its).steps)
            trouble = None if wrong or result['passed'] or result['stopped'] else trouble_of(device, result)
            if trouble:    # it says nothing of the app: once more, on a device that is well
                tell('again', why=trouble, gave_up=False)
                device = now_at(get_ready(its, serial, out, stop, options, restart='slow' in trouble))
                for said in modules.join(device): tell('module', why=said)
                device.on_check = point
                job.first, job.kept = 1, {}
                device.patient = True
                result = turned(job)
                device.patient = False
            cut_off = result['stopped'] and all(c['result'] == 'PASS' for c in result['checks'])
            if result['passed'] or cut_off: failed.pop(job.name, None)
            else: failed[job.name] = job, result['modules']
            tell('ends', test=job.name, result='passed' if result['passed'] else 'stopped' if cut_off else 'did not pass', whole=result)
            if result.get('app_gone'): raise Stuck(result['app_gone'])    # every test after it would fail, and say nothing new

        def when_free(job):
            """Does it now, or for a test that only one device may do at a time, once the others are through with theirs."""
            if not job.alone():
                if not stop.is_set(): one(job)
                return
            while not turn.acquire(timeout=5):
                device.alive()
                if news(): return
            holder.value = serial.encode()
            try:
                if not stop.is_set(): one(job)
            finally:
                holder.value = b''
                turn.release()

        def its_turn(job):
            """Whether it can begin now: no other device is at a test that only one may do at a time."""
            if not job.alone(): return True
            if not turn.acquire(block=False): return False
            turn.release()
            return True

        left, at_once = list(jobs), set()
        while not news():    # otherwise a fix came, or a pause: run() starts this again, with that first or when it is over
            # between two tests no module is in use: one that was changed since is taken now
            for said in its.look_at_modules(): print(f'\n{said}'); tell('module', why=said)
            for name, (job, those) in list(failed.items()):    # that they failed says nothing of the version there is now
                if not modules.newer(those): continue
                del failed[name]
                at_once.add(name)
                print(f'\n{name} is done again: it did not pass with a module that was changed since')
                left = [replace(job, first=1, kept={})] + [x for x in left if x.name != name]
            if not left: break
            later = put_off(options['out'])
            order = sorted(left, key=lambda job: (job.name not in at_once, job.name in later))
            job = next((job for job in order if its_turn(job)), order[0])    # it waits for another device only when it has nothing else to do
            left.remove(job)
            at_once.discard(job.name)
            # looked at once more: the file of devices, or the test, may be another one since the run was started
            why_not = inventory.allowed(serial, job.file, its) if Path(job.file).exists() else 'its file is not there any more'
            if why_not: print(f'\n## {job.name} is left out: {why_not}'); tell('skips', test=job.name)
            else: when_free(job)
        finished = not stop.is_set()
    except Halted: pass
    except Stuck as e:    # said in plain words where it was raised: no traceback
        print(f'\nthe device leaves the run: {e}')
        why = str(e)
    except Exception as e:
        traceback.print_exc(file=sys.stdout)
        why = f'{type(e).__name__}: {e}'
        if options['fast']: stop.set()
    try:    # what each module did to the device is put back, also when the run was stopped
        for said in modules.leave(): print(f'    {said}'); tell('module', why=said)
    except Exception as e: print(f'    putting back what modules did went wrong: {type(e).__name__}: {e}')
    tell('left', finished=finished, why=why)


class Worker:
    """A device's process, from outside: what it has sent, and whether it still gets on."""

    def __init__(self, serial, name, jobs, options, shared):
        self.serial, self.name, self.jobs, self.options, self.shared = serial, name, jobs, options, shared
        self.due = set()    # tests with a fix, not done again yet
        self.result = {'device': name, 'serial': serial, 'android': '', 'screen': '', 'app': '', 'finished': False, 'why': '', 'tests': []}
        self.over, self.starts, self.hung = False, 0, 0
        self.through = False    # whether it left because it had done all it had
        self.at, self.ended_in, self.given_up = None, {}, {}    # the test it is in; how often its process ended in each; why one is left alone
        self.fixes = []    # that came since it was started
        self.fixed = {}    # how many came for each test
        self.has_failed = set()    # tests that did not pass at some time, whatever became of them
        self.recheck = options['recheck']    # how many times what passes after a fix has to pass again
        self.owed = {}    # test: how many times it still has to
        self.told_owed = {}
        self.read = 0    # how many messages for the run it knows of
        self.paused = False    # it ends the test it is in, and waits for --resume

    def start(self, jobs=None, install=False, jammed=False):
        """jammed: it hung before, and an emulator is started again first."""
        self.pipe, end = multiprocessing.Pipe(duplex=False)
        # the app's version is only known once it was installed, and the device was ready
        self.at = None
        again = {job.name for job in jobs or self.jobs}
        its = {t['name']: t.get('modules', {}) for t in self.result['tests'] if not t['passed'] and not t['stopped']}
        failed = [(job, its[job.name]) for job in self.jobs if job.name in its and job.name not in again]
        options = {**self.options, 'failed': failed, 'jammed': jammed, 'given_up': self.given_up, 'read': self.read, 'install': install or (self.options['install'] and not self.result['app'])}
        start = self.serial, jobs or self.jobs, options, self.starts > 0, dict(self.fixed)
        self.process = multiprocessing.Process(target=work, args=(self.name, start, self.shared, end), daemon=True)
        self.starts += 1
        self.quiet, self.sign, self.seen = 0, None, time.monotonic()
        self.process.start()
        end.close()    # ours: so that the pipe ends when the process does

    def hangs(self):
        """Whether it gave no sign for long. Time counts only while this looks: a PC that slept isn't a process that hung."""
        sign = Path(self.options['out'], self.name, 'alive')
        now, at = time.monotonic(), sign.stat().st_mtime if sign.exists() else None
        self.quiet = 0 if at != self.sign else self.quiet + min(5, now - self.seen)
        self.sign, self.seen = at, now
        return self.quiet > QUIET

    def left_to_do(self):
        """First the tests that failed and have a fix now, then those it didn't come to, then those that passed, when
        the app is another one since. Nothing else is done again without a fix."""
        failed = {t['name'] for t in self.result['tests'] if not t['passed']}
        double_back = [job for job in self.jobs if job.name in failed & self.due]
        through = {t['name'] for t in self.result['tests']}
        rest = [job for job in self.jobs if job.name not in through]
        once_more = [job for job in self.jobs if job.name in self.owed]
        return [replace(job, first=1, kept={}) for job in double_back + rest + once_more]

    def again(self, why, jammed=False):
        """Starts it once more, with the test it was in and those after it; gives up the second time."""
        self.process.kill()
        self.process.join(10)
        turn, holder, _ = self.shared
        if holder.value == self.serial.encode(): holder.value = b''; turn.release()    # the others wait for it
        jobs = self.left_to_do()
        if self.paused:    # only the test it was in; the rest waits
            jobs = [job for job in jobs if job.name == self.at]
            if not jobs: self.over = self.through = True; return {'event': 'again', 'at': time.strftime('%H:%M:%S'), 'device': self.name, 'why': f'{why}, as it was paused', 'gave_up': False}
        if self.at:    # twice in the same test: that one is left alone, the device goes on with the others
            self.ended_in[self.at] = self.ended_in.get(self.at, 0) + 1
            if self.ended_in[self.at] > 1: self.given_up[self.at], jammed = why, False
            jobs.sort(key=lambda job: job.name != self.at)
        else: self.hung += 1
        if self.hung > 1 or not jobs:
            self.over, self.result['why'] = True, f'{why}; see {Path(self.options["out"], self.name, "log.txt")}'
        else: self.start(jobs, jammed=jammed)
        return {'event': 'again', 'at': time.strftime('%H:%M:%S'), 'device': self.name, 'why': why, 'gave_up': self.over}

    def halted(self, why):
        """While the run waits to go on in a new core: a device that hangs, or whose process ended, isn't started again
        here. It leaves; the new core starts it with what it has left, the test it was in from its first step."""
        self.process.kill()
        self.process.join(10)
        turn, holder, _ = self.shared
        if holder.value == self.serial.encode(): holder.value = b''; turn.release()    # the others wait for it
        self.over = True
        return {'event': 'left', 'at': time.strftime('%H:%M:%S'), 'device': self.name, 'finished': False, 'why': f'{why}; it goes on in the new core'}

    def more(self, told, next_one):
        """Tests were added (see --add): after those it has, or before them; then one that waits already moves up too."""
        known, its = {job.name for job in self.jobs}, project.Project(self.options['project'])
        new = [Job(file=t['file'], values=t['values'], sideways=t['sideways']) for t in told if self.name in t.get('devices', [self.name])]
        new = [job for job in new if not inventory.allowed(self.serial, job.file, its)]
        if next_one:
            names = {job.name for job in new}
            self.jobs = new + [job for job in self.jobs if job.name not in names]
        else: self.jobs = self.jobs + [job for job in new if job.name not in known]

    def pull(self, names):
        """Tests were taken out (see --remove): those it didn't begin yet. What was done already stays, with its result."""
        stays = {t['name'] for t in self.result['tests']} | {self.at}
        self.jobs = [job for job in self.jobs if job.name not in names or job.name in stays]
        for name in names: self.owed.pop(name, None); self.due.discard(name)

    def from_now(self, again, listed):
        """What passes after a fix has to pass again so many times; those on the to-do list (listed) that did already, too."""
        more, self.recheck = max(0, again - self.recheck), max(again, self.recheck)
        for t in self.result['tests']:
            if more and t['passed'] and t['name'] in listed: self.owed[t['name']] = self.owed.get(t['name'], 0) + more

    def new_app(self, only_failed):
        """What passed did so with another app than is there now. only_failed: of that, what had failed before."""
        for t in self.result['tests']:
            if t['passed'] and (t['name'] in self.has_failed or not only_failed): self.owed[t['name']] = max(self.owed.get(t['name'], 0), self.recheck or 1)

    def count(self, whole):
        """Whether a test that ended has to pass again: it did not pass before, or is being rechecked already."""
        name, before = whole['name'], next((t for t in self.result['tests'] if t['name'] == whole['name']), None)
        left = self.owed.pop(name, None)
        if not whole['passed'] and not whole['stopped']: self.has_failed.add(name)
        if not whole['passed']: return
        left = left - 1 if left else self.recheck if before and not before['passed'] and not before['stopped'] else 0
        if left: self.owed[name] = left

    def goes_on(self):
        """Whether it is through with what it had, but there is more to do: a fix came, or something has to pass again."""
        return self.over and not self.rests() and self.hung <= 1 and bool(self.fixes or self.owed and self.result['finished'])

    def rests(self):
        """Whether it is paused and through with the test it was in, with more to do after --resume."""
        return self.paused and self.over and self.hung <= 1 and bool(self.left_to_do())

    def named(self, tests): return {job.name for job in self.jobs if job.name in tests or Path(job.file).stem in tests}

    def counted(self):
        """Takes what --fixed said since it was started last: each test named is done again, as one more try."""
        fixed, installs = {name for fix in self.fixes for name in fix['tests']}, [fix for fix in self.fixes if fix['install']]
        self.fixes = []
        for name in fixed:
            self.fixed[name] = self.fixed.get(name, 0) + 1
            for of in (self.ended_in, self.given_up): of.pop(name, None)    # another try
        if installs: self.new_app(all(fix['only_failed'] for fix in installs))    # with the test it was in as that came
        self.due |= self.named(fixed)    # with those of earlier fixes it didn't come to yet
        return installs

    def double_back(self):
        """A fix came (see --fixed): goes on in a new process, which reads the tests and the project afresh."""
        installs = self.counted()
        jobs = self.left_to_do()
        if not jobs: self.result['finished'] = self.through; return    # the news was for others: it stays as it left
        if self.starts: self.process.join(30)
        self.over = False
        self.result['why'] = ''
        self.start(jobs, bool(installs))

    def take(self, point):
        """Keeps what is for the results; the point as others should see it."""
        for k in ('android', 'screen', 'app'): self.result[k] = point.get(k) or self.result[k]
        if point.get('event') == 'begins': self.at = point['test']
        if point.get('event') == 'ends': self.at = None
        if point.get('event') == 'ends':    # a test done once more counts as it went then
            whole = point['whole']    # kept in points.jsonl too: a run that goes on in another core reads it back
            self.due.discard(whole['name'])
            self.count(whole)
            self.result['tests'] = [t for t in self.result['tests'] if t['name'] != whole['name']] + [whole]
        if point.get('event') == 'left': self.over, self.through = True, point['finished']; self.result.update(finished=point['finished'] and not self.fixes, why=point['why'])
        return point


MANIFEST = 'manifest.json'


def manifest_takes(m, point):
    """Takes one line of points.jsonl into the run's manifest: which driver code it ran in from when, and which version of
    each module each device used from when. Whether that changed anything."""
    e, at = point.get('event'), point.get('at', '')
    if e == 'started':
        m.clear()
        m.update(run=f"{point.get('run', '')} {at}", cores=[{'core': point.get('core', ''), 'from': at, 'how': 'started'}], refused=[], devices={})
    elif e == 'carried on':
        m['cores'].append({'core': point['core'], 'from': at, 'how': 'back, the new code failed' if point.get('back') else point.get('kind', '')})
    elif e == 'core refused': m['refused'].append({'at': at, 'why': point['why']})
    elif e == 'core failed': m['refused'].append({'at': at, 'core': point.get('to', ''), 'why': point['why']})
    elif e == 'begins' and 'devices' in m:
        mine = m['devices'].setdefault(point['device'], {'modules': {}, 'changes': []})
        now = point.get('modules') or {}
        for name in sorted({*mine['modules'], *now}):
            was, then = mine['modules'].get(name), now.get(name)
            if was and was != then: mine['changes'].append({'at': at, 'module': name, 'from': was, 'to': then or 'gone'})
        if mine['modules'] == now: return False
        mine['modules'] = dict(now)
    else: return False
    return True


def run(jobs, options, carried=None):
    """Starts all devices together; tells each check as it comes, and writes the results. jobs: (serial, name, tests).
    carried: a run that goes on in this core (see carry_on()), with what it knows already; its devices start from there.
    Ends with the run's result code, or core.HANDOVER when it goes on in another core (the launcher starts that one)."""
    out = Path(options['out'])
    out.mkdir(parents=True, exist_ok=True)
    core.watch_launcher()
    starting = options.pop('starting', {})    # name: (serial, tests), of devices that were started and aren't up yet
    up = {}    # name: whether it came up
    for name, (serial, _) in starting.items():
        threading.Thread(target=lambda n=name, s=serial: up.__setitem__(n, health.comes_up(s, 360)), daemon=True).start()
    if not carried: before_run(jobs, options, starting)    # each module's before_run(): a Stuck there and nothing is run
    shared = multiprocessing.Semaphore(1), multiprocessing.Array('c', 200), multiprocessing.Event()
    workers = carried['workers'](shared) if carried else [Worker(serial, name, tests, options, shared) for serial, name, tests in jobs]
    swap = None    # a core that was asked for (run.py --core): {'core': its ID, 'now': whether the devices stop where they are}
    # one writer: the devices send what they have to this process, which writes it down line by line, each on the disk
    # before the next. Readers take only whole lines (see disk.json_lines)
    with open(out / 'points.jsonl', 'a' if carried else 'w', encoding='utf8') as told:
        manifest = {}
        if carried:
            for p in cases.points(out) or []: manifest_takes(manifest, p)

        def tell(line):
            told.write(json.dumps(line, ensure_ascii=False) + '\n'); told.flush(); os.fsync(told.fileno())
            if manifest_takes(manifest, line):    # for the report, --resume and anybody who asks what ran where
                try: disk.write_json(out / MANIFEST, manifest, backup=True)
                except OSError as e: print(f'(the run manifest could not be written: {e}; the run goes on)', flush=True)

        def came(worker):
            """Takes what a device sent."""
            try:
                point = worker.pipe.recv()
                took = (point.get('whole') or {}).get('took') or {}
                point = worker.take(point)
            except (EOFError, OSError):
                tell(worker.halted('its process ended by itself') if swap else worker.again('its process ended by itself'))
                return
            if point.get('event') == 'skips':
                worker.jobs = [job for job in worker.jobs if job.name != point['test']]
                who_does_what(point['at'])
                return
            if 'event' not in point:
                todo.take(point)
                what = point['test'], point['check']
                if point['result'] != 'PASS' and what not in said:    # at once, so that it can be looked into while the rest goes on
                    said.add(what)
                    print(f"{line(todo.find(*what))}\n    {point['picture']}", flush=True)
            elif point.get('result') == 'passed': todo.passed(point['test'], point['device'])
            if point.get('event') == 'module' and point['why'] not in said: said.add(point['why']); print(point['why'], flush=True)
            if point.get('event') == 'asks': print(f"{point['device']}: {point['why']}", flush=True)
            if point.get('event') == 'moved':    # a phone on Wi-Fi under another name: started again, it is that one
                worker.serial = worker.result['serial'] = point['serial']
                print(f"{point['device']} answers as {point['serial']} now", flush=True)
            for slow in past.take(point, took):
                print(slow, flush=True)
                tell({'event': 'slow', 'at': point['at'], 'device': point['device'], 'why': slow})
            tell(point)
            if point.get('event') == 'ends': see_what_waits()
            if point.get('event') == 'ends': see_what_is_owed(worker)
            if worker.goes_on() and not swap: worker.double_back()
            if options['verbose'] and 'event' not in point: print(in_words(point), flush=True)
        todo = ToDo(out, project.Project(options['project']).advice, options['recheck'], carried=bool(carried))
        past = History(out, options['project'])
        said = carried['said'] if carried else set()
        # which program the run is, so a run killed from outside is known as gone at once (cases.gone); written before
        # the run says it began. The launcher, which lives through every change of core, or this program without one
        (out / 'alive').write_text(os.environ.get('SCREEN_DRIVER_LAUNCHER') or str(os.getpid()), encoding='utf8')
        if carried:
            tell({'event': 'carried on', 'at': time.strftime('%H:%M:%S'), 'core': CORE, 'from': carried['from'], 'kind': carried['kind'],
                  'back': carried.get('back', False),    # True: the new core could not take over, and this older one goes on
                  'again': {w.name: [t for t in carried['cut'].get(w.name, []) if t] for w in workers if carried['cut'].get(w.name)},
                  'left': {w.name: [job.name for job in w.left_to_do()] for w in workers if not w.over}})
            print(f"the run goes on with core {CORE}" + (' (the one it had before)' if carried.get('back') else ''), flush=True)
        else:
            todo.write()
            titles = {job.name: job.title() for *_, tests in jobs for job in tests}
            tell({'event': 'started', 'owes': True, 'run': time.strftime('%Y-%m-%d'), 'at': time.strftime('%H:%M:%S'), 'devices': [w.name for w in workers], 'absent': options['absent'], 'tests': titles,
                  'of': {w.name: [job.name for job in w.jobs] for w in workers}, 'core': CORE,
                  'jobs': {name: {'serial': serial, 'tests': [job.told() for job in tests]} for serial, name, tests in jobs},
                  'settings': [name for name in project.Project(options['project']).settings if name in os.environ],    # not what they are: see add()
                  'options': {**{k: options[k] for k in ('app', 'stay', 'autopilot', 'project', 'fast', 'recheck', 'only_failed', 'restart', 'verbose')},
                              'given': {k: v for k, v in options['given'].items() if not SECRET.search(k)}}})
            (out / FIXES).unlink(missing_ok=True)

        def who_does_what(at): tell({'event': 'of', 'at': at, 'of': {w.name: [job.name for job in w.jobs] for w in workers}})

        def see_what_is_owed(w):
            # a check that passed in a test that did not has to pass again with it
            failed = {t['name']: w.recheck for t in w.result['tests'] if not t['passed']}
            todo.owe(w.name, {**failed, **w.owed})
            if w.owed == w.told_owed: return
            w.told_owed = dict(w.owed)
            tell({'event': 'owes', 'at': time.strftime('%H:%M:%S'), 'device': w.name, 'tests': w.owed})

        def see_what_waits():
            failed = [t['name'] for w in workers for t in w.result['tests'] if not t['passed'] and not t['stopped'] and t['name'] not in w.due]
            later = sorted({name for name in failed if failed.count(name) > 1})
            if later != put_off(out): disk.write_json(out / LATER, later)

        def hand_over():
            """Every device has left: what the run still has to do goes on in the new core, started by the launcher."""
            later = {name: [serial, [job.told() for job in tests]] for name, (serial, tests) in starting.items()}
            disk.write_json(out / 'core' / 'next.json', {'core': swap['core'], 'now': swap['now'], 'at': time.strftime('%H:%M:%S'), 'starting': later})
            # for watch-out.py and any other reader: what kind of switch, from what to what, and what it cost
            tell({'event': 'core', 'at': time.strftime('%H:%M:%S'), 'from': CORE, 'to': swap['core'], 'now': swap['now'],
                  'kind': 'now' if swap['now'] else 'between tests', 'cut': swap['cut'],
                  'waiting': sorted(starting)})
            print(f"every device has left: the run goes on with the new core {swap['core']}", flush=True)
            return core.HANDOVER
        see_what_waits()
        fixes = carried['fixes'] if carried else 0    # how many were taken
        told_rest = False    # whether it was said that everything waits
        refusals = carried['refusals'] if carried else 0    # how many it told; one that came during a hand-over is told now
        if not carried: (out / 'core' / 'refused.jsonl').unlink(missing_ok=True)
        for w in workers:
            if carried: w.read = fixes
            if not w.over: w.start(w.left_to_do() if carried else None)
        while True:
            (out / 'alive').touch()    # for watch-out.py: without it this run was cut off
            for refused in disk.json_lines(out / 'core' / 'refused.jsonl')[refusals:]:
                refusals += 1
                tell({'event': 'core refused', 'at': refused['at'], 'why': refused['why'], 'core': CORE})
            for fix in fixes_in(out)[fixes:]:
                fixes += 1
                if fix.get('core'):
                    if fix['core'] == CORE: print('the core that was asked for is the one this run has already', flush=True)
                    else:
                        swap = {'core': fix['core'], 'now': bool(fix.get('now')) or bool(swap and swap['now']),
                                'cut': {w.name: w.at for w in workers if not w.over and w.at} if fix.get('now') else {}}
                        print(f"core {swap['core']} from now on: " + ('every device stops where it is; what it was in is done again from its start' if swap['now']
                              else 'each device ends the test it is in first'), flush=True)
                        if swap['now']: shared[2].set()    # each device stops at its next move, and puts back what its test took away
                take_fix(fix, workers, options, todo, fixes, tell=tell)
                if 'pause' in fix or fix.get('joins'): told_rest = False
                see_what_waits()
            for w in workers:    # the others when they leave, after the test they are in
                if w.goes_on() and not swap: w.double_back()
            for name in [n for n in starting if n in up]:
                serial, tests = starting.pop(name)
                if not up[name]:
                    print(f'{name} was started but did not come up in 6 minutes: look at its window. The run goes on without it', flush=True)
                    continue
                workers.append(Worker(serial, name, tests, {**options, 'cut_off': False}, shared))
                workers[-1].read = fixes    # what --fixed said so far was about tests it hasn't done
                workers[-1].paused = bool(workers[:-1]) and all(w.paused for w in workers[:-1])
                options['absent'] = [d for d in options['absent'] if d != name]
                print(f'{name} is up and joins the run', flush=True)
                tell({'event': 'joined', 'at': time.strftime('%H:%M:%S'), 'device': name, 'serial': serial})
                who_does_what(time.strftime('%H:%M:%S'))
                if swap: workers[-1].over = True    # it begins in the new core
                else: workers[-1].start()
            busy = [w for w in workers if not w.over]
            if swap and not busy: return hand_over()    # a device still starting is watched for by the new core
            if not busy and starting: time.sleep(1); continue    # one is still starting
            if not busy:
                if not any(w.rests() for w in workers): break    # after looking for news once more: tests can be added until the end
                if not told_rest: told_rest = True; tell({'event': 'rests', 'at': time.strftime('%H:%M:%S')})    # for --wait
                time.sleep(1)
                continue
            ready = multiprocessing.connection.wait([w.pipe for w in busy], timeout=2)
            for w in busy:
                if w.pipe in ready: came(w)
                elif w.hangs(): tell(w.halted(f'it gave no sign for {QUIET // 60} minutes') if swap else w.again(f'it gave no sign for {QUIET // 60} minutes', jammed=True))
        result, code = finish(out, [{**w.result, 'rechecks': w.owed} for w in workers], todo, options)
        tell({'event': 'done', 'at': time.strftime('%H:%M:%S'), 'result': result})
    return code


def before_run(jobs, options, starting):
    """Each module's before_run(run), once, before any device begins: run.values (what was given), run.devices {name:
    serial}, run.tests {device: [test names]}, run.needs (what any of the tests needs of a device), run.project, run.out.
    A module that finds the run can't go on raises Stuck, and nothing is run."""
    its = project.Project(options['project'])
    every = [*jobs, *((serial, name, tests) for name, (serial, tests) in starting.items())]
    found = set()
    for *_, tests in every:
        for job in tests:
            try: found |= needs(job.file, its).needs
            except Exception: pass    # what is wrong with a test the run says where it comes to it
    run = types.SimpleNamespace(values=dict(options['given']), devices={name: serial for serial, name, _ in every},
                                tests={name: [job.name for job in tests] for _, name, tests in every}, needs=found,
                                project=its.folder, out=Path(options['out']))
    try: modules.before_run(run)
    except Stuck as e: raise SystemExit(f'nothing was run: {e}') from None


def take_fix(fix, workers, options, todo, fixes, tell=None):
    """What run.py --fixed, --add, --remove, --pause, --resume or --core told the run: each device takes its part. tell:
    None while a run that goes on in a new core reads back what it was told before (see carry_on()): then nothing is
    told again, the to-do list is as it was written, and no device is started or joins."""
    now = time.strftime('%H:%M:%S')
    fix['only_failed'] = fix['only_failed'] or options['only_failed']
    # with another app everything is checked again: then what had not passed yet has to pass twice too
    again = max(fix['recheck'] or 0, 1 if fix['install'] else 0)
    if tell:
        todo.from_now(again)
        todo.fixed(fix['tests'], fix['devices'])
        tell({'event': 'fixed', 'at': now, **fix})
        for name, serial in fix.get('joins', {}).items():
            if any(w.serial == serial for w in workers): continue
            workers.append(Worker(serial, name, [], {**options, 'cut_off': False}, workers[0].shared if workers else None))
            workers[-1].over = workers[-1].through = True    # it has had nothing to do so far
            workers[-1].paused = all(w.paused for w in workers[:-1])
            options['absent'] = [d for d in options['absent'] if d != name]
            tell({'event': 'joined', 'at': now, 'device': name, 'serial': serial})
    for w in workers:
        w.read = fixes
        if 'pause' in fix and (not fix['devices'] or w.name in fix['devices']): w.paused = fix['pause']
        w.fixes.append(fix)
        w.due |= w.named(fix['tests'])
        w.from_now(again, {x['test'] for x in todo.items if w.name in x['done']})
        if fix['install']: w.new_app(fix['only_failed'])
        w.more(fix['add'], fix['next'])
        if not fix['devices'] or w.name in fix['devices']: w.pull(fix.get('remove', []))
        if not tell: w.counted()    # as if it had gone on with it: what --fixed said counts once
    if not tell: return
    for w in workers:
        failed = {t['name']: w.recheck for t in w.result['tests'] if not t['passed']}
        todo.owe(w.name, {**failed, **w.owed})
        if w.owed != w.told_owed:
            w.told_owed = dict(w.owed)
            tell({'event': 'owes', 'at': now, 'device': w.name, 'tests': w.owed})
    if 'pause' in fix or fix.get('joins'): tell({'event': 'paused', 'at': now, 'devices': [w.name for w in workers if w.paused]})
    tell({'event': 'of', 'at': now, 'of': {w.name: [job.name for job in w.jobs] for w in workers}})


def carry_on(a):
    """--carry-on (the launcher gives it, never a person): the run that is going on, in this core from here on. All it
    knows is read back from what it wrote down, in order; then each device goes on with what it has left. A test that
    was cut off in the middle by --core now is done again from its first step: what a device is like halfway through a
    test is anybody's guess. What passed is never done again."""
    out = Path(a.out)
    points = cases.points(out)
    if not points or points[0].get('event') != 'started': raise SystemExit('there is no run to go on with in ' + str(out))
    start = points[0]
    was = start['options']
    options = {'out': str(out), 'absent': start.get('absent', []), 'app': was.get('app') or a.app, 'stay': was.get('stay', a.stay),
               'autopilot': was.get('autopilot', a.autopilot), 'project': was['project'], 'fast': was.get('fast', a.fast),
               'recheck': was.get('recheck', a.recheck or 0), 'only_failed': was.get('only_failed', a.recheck_failed),
               'restart': was.get('restart', a.restart), 'verbose': was.get('verbose', a.verbose), 'install': False, 'cut_off': True,
               # what is secret was never written down: it comes from the command line it was started with, as before
               'given': {**was.get('given', {}), **a.given}}
    nxt = disk.read_json(out / 'core' / 'next.json', {})
    options['starting'] = {name: (serial, [Job(**{k: t[k] for k in ('file', 'values', 'sideways')}) for t in tests])
                           for name, (serial, tests) in (nxt.get('starting') or {}).items()}
    still_starting = set(options['starting'])    # run() takes them out of options: they are watched for there
    handed = next((p for p in reversed(points) if p.get('event') == 'core'), {})
    known = jobs_of(points)
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    told_fixes = [p for p in points if p.get('event') == 'fixed']
    said = {(p['test'], p['check']) for p in points if 'event' not in p and p.get('result') in ('FAIL', 'STUCK')}
    todo = ToDo(out, {}, options['recheck'], carried=True)

    def workers(shared):
        made = {name: Worker(job['serial'], name, [known[n] for n in has.get(name, []) if n in known], options, shared)
                for name, job in start['jobs'].items() if name not in still_starting}
        for w in made.values(): w.starts = 1    # its log and pictures so far are kept
        for p in points[1:]:
            w = made.get(p.get('device'))
            event = p.get('event')
            if event == 'fixed': take_fix(dict(p), list(made.values()), options, todo, 0)
            elif not w: continue
            elif event == 'ends' and 'whole' not in p: w.at = None    # written by an older driver: counts as not done
            elif event in ('begins', 'ends', 'left'): w.take(dict(p))
            elif event == 'owes': w.owed = dict(p['tests']); w.told_owed = dict(p['tests'])
            elif event == 'moved': w.serial = w.result['serial'] = p['serial']
            elif event == 'again':
                if w.at: w.ended_in[w.at] = w.ended_in.get(w.at, 0) + 1
                if w.at and w.ended_in[w.at] > 1: w.given_up[w.at] = p['why']
                if p.get('gave_up'): w.hung = 2    # given up: it stays out, as it was
            if event == 'paused':
                for x in made.values(): x.paused = x.name in p['devices']
        for w in made.values():
            # cut off by the core change: done again from its first step. A test the device was in when its process was
            # ended has no end in what was written down, and comes again by itself
            w.result['tests'] = [t for t in w.result['tests'] if not t['stopped']]
            w.at, w.over = None, True
            jobs = w.left_to_do()
            if w.hung > 1: continue    # given up before
            if not jobs: w.through = True; w.result['finished'] = True; continue
            w.through = False
            if not w.paused: w.over = False
        return list(made.values())

    cut = {name: [test] for name, test in (handed.get('cut') or {}).items()}
    return run(None, options, {'workers': workers, 'fixes': len(told_fixes), 'said': said, 'from': handed.get('from', ''),
                               'kind': handed.get('kind', 'between tests'), 'cut': cut, 'back': a.carry_back,
                               'refusals': sum(p.get('event') == 'core refused' for p in points)})


def swap_core(a):
    """--core: the run that is going on takes the driver's code as it is now. Each device ends the test it is in first;
    with "now" they stop where they are and do that test again from its start. A snapshot that can't run is refused,
    and the run goes on as it is."""
    if a.core not in ('', 'now'): raise SystemExit(f'--core takes nothing, or "now"; not {a.core}')
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on: the next run takes the driver as it is then, by itself')
    if 'core' not in points[0]: raise SystemExit('this run was started before a run could change its core: it goes on as it is, and the next run takes the new one')
    now_in = next((p.get('core') or p.get('to') for p in reversed(points) if p.get('event') in ('started', 'carried on', 'core')), '')
    try: new = core.snapshot(a.out)
    except core.CoreError as e:
        # for the run's record, so that watch-out.py and others can say so. Not in fixed.jsonl: every device leaves its
        # test when something comes in there
        try: disk.append_json(Path(a.out, 'core', 'refused.jsonl'), {'at': time.strftime('%H:%M:%S'), 'why': str(e)})
        except OSError: pass    # the run then doesn't hear of it; it goes on as it is all the same
        raise SystemExit(f'the run goes on as it is: {e}') from None
    if new == now_in: print(f'the run has this core already ({new})'); return
    if not tell_run(a, '', [], {'core': new, 'now': a.core == 'now'}): raise SystemExit('the run ended just then: the next run takes the new core by itself')
    print(f'core {new} is taken: ' + ('every device stops where it is, puts back what its test took away, and does that test again from its start in the new core'
                                     if a.core == 'now' else 'each device ends the test it is in, then the run goes on in the new core'))


def from_snapshot(a):
    """Starts the run from a snapshot of the driver's code (see core.py), and stays to start it again from another one
    when the run hands over (run.py --core). Gives the run's exit code.

    A new core that can not take the run over (it ends before it says "carried on") gets one more chance in no way:
    the run goes back to the core it had, which says so in points.jsonl ("core failed", then "carried on" with back).
    Only when that fails too does the run stop, as if cut off: --resume goes on with it."""
    try: now = core.snapshot(a.out)
    except core.CoreError as e: raise SystemExit(f'nothing was run: {e}') from None
    core.tidy(a.out, {now})
    argv, back = sys.argv[1:], None    # back: the core to go back to when the one starting now can't take over
    while True:
        env = {**os.environ, 'SCREEN_DRIVER_HOME': str(HOME), 'SCREEN_DRIVER_CORE': now, 'SCREEN_DRIVER_LAUNCHER': str(os.getpid()),
               'SCREEN_DRIVER_BUILT': '1'}    # built already, if it had to be: not once more in there
        told_before = len(cases.points(a.out) or [])
        program = subprocess.Popen([sys.executable, str(core.folder(a.out, now) / 'run.py'), *argv], env=env)
        keep_alive = threading.Event() if back else None
        if keep_alive: threading.Thread(target=still_alive, args=(a.out, keep_alive), daemon=True).start()
        stopped_by_hand = False
        while True:
            try: code = program.wait(); break
            except KeyboardInterrupt: stopped_by_hand = True    # it has the Ctrl+C too, and ends as it does without a snapshot
        if keep_alive: keep_alive.set()
        if back and not took_over(a.out, told_before, now):
            why = f'the new core {now} ended (code {code}) before it took the run over'
            if back == now:
                print(f'{why}, and so did the one before it: the run stops here. --resume goes on with it', flush=True)
                disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': '', 'why': why}, locked=False)
                return 2
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            # the run's own program is gone: the launcher is the only writer now
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now    # a second failure ends it
            continue
        told = cases.points(a.out) or []
        if code != core.HANDOVER and back and back != now and not stopped_by_hand and told and told[-1].get('event') not in ('done', 'core'):
            # a new core that took the run over and broke later in it: once more in the one it had before
            why = f'the new core {now} ended (code {code}) in the middle of the run'
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now
            continue
        if code != core.HANDOVER: return code
        nxt = disk.read_json(Path(a.out, 'core', 'next.json'), {})
        then = nxt.get('core', '')
        if not then or not core.is_whole(core.folder(a.out, then), then):
            print(f'the run was to go on in core {then or "?"}, which is not there whole: it goes on in core {now}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': then, 'back_to': now,
                                                           'why': 'the new core is not there whole'}, locked=False)
            then = now
        back, now, argv = now, then, ['--carry-on', *sys.argv[1:]]


def took_over(out, told_before, now):
    """Whether the core started last said, in what it wrote after told_before lines, that it carried the run on."""
    return any(p.get('event') == 'carried on' and p.get('core') == now for p in (cases.points(out) or [])[told_before:])


def still_alive(out, done):
    """While one core hands over to another, the run still counts as going on: for --fixed, --add, --wait, watch-out."""
    while not done.wait(2):
        try: Path(out, 'alive').touch()
        except OSError: pass


def in_words(p):
    """A point in one line: what and where, then why and the picture when it didn't pass."""
    said = f"{p['at']} {p['result']} [{p['device']}, Android {p['android']}] {p['test']} step {p['step']}: {p['check']}"
    if p['result'] == 'PASS': return said
    return f"{said}\n    why: {p['why'][:600]}\n    picture: {p['picture']}"


def finish(out, devices, todo, options):
    """The results of all devices in one file; the to-do list, and the same last line every time."""
    checks = [c['result'] for d in devices for t in d['tests'] for c in t['checks']]
    failed, stuck = checks.count('FAIL'), checks.count('STUCK')
    whole = bool(checks) and not stuck and all(d['finished'] and not d['rechecks'] for d in devices)
    verdict = 'FAILED' if failed else 'PASSED' if whole else 'STUCK'
    path = out / 'results.json'
    try:
        disk.write_json(path, {'result': verdict, 'checks': len(checks), 'failed': failed, 'stuck': stuck, 'not_connected': options['absent'], 'to_do': todo.items,
                               'devices': devices}, backup=True, indent=2)
    except OSError as e: print(f'the results could not be written to {path}: {e}; what the run came to is in points.jsonl', flush=True)
    for d in devices:
        if not options['verbose'] and not d['why']: continue
        tests = ', '.join(f"{t['name']} {'passed' if t['passed'] else 'stopped' if t['stopped'] else 'did not pass'} "
                          f"({t['seconds']} s)" for t in d['tests'])
        print(f"{d['device']}: {tests or 'nothing'}{'; ' + d['why'] if d['why'] else ''}")
    if todo.items: print('all that was found:')
    for x in todo.items: print(line(x))
    missing = f" not-connected={','.join(options['absent'])}" if options['absent'] else ''
    print(f"DONE {verdict} checks={len(checks)} failed={failed} stuck={stuck}{missing} results={path}", flush=True)
    return verdict, {'PASSED': 0, 'FAILED': 1, 'STUCK': 2}[verdict]


# --- what to run


def excluded(names, folder):
    """The serials --exclude-devices means, of names, groups and serials. A name nobody knows stops everything: with a
    slip of the pen the device would be used after all."""
    here, devices = health.connected(), inventory.Devices(folder)
    out = set()
    for d in names or []:
        if d in devices.part('groups'): serials = [s for name in devices.inside(d) for s in devices.serials(name)]
        elif d in devices.part('devices'): serials = devices.serials(d)
        elif d in here: serials = [d]
        else: raise SystemExit(f'--exclude-devices: there is no {d}; there are ' + ', '.join(dict.fromkeys([*devices.part('groups'), *devices.part('devices'), *map(devices.name, here)])))
        out.update(serials)
    return out


def absent(asked, folder, without=()):
    """The devices meant by a group or by "all" that aren't connected. They don't stop the others, but a run that passed
    without them must say so."""
    here, devices = health.connected(), inventory.Devices(folder)
    known = devices.part('devices')
    names = [name for d in asked or [] for name in (known if d == 'all' else devices.inside(d) or ([d] if d in known else []))]
    return [name for name in dict.fromkeys(names) if not devices.is_here(name, [*here, *without])]


def chosen(asked, folder, without=()):
    """The devices to use, as {name: serial}: by the names and groups in devices.yaml, or by serial. without: serials
    that are left alone, however they were asked for."""
    here, devices = health.connected(), inventory.Devices(folder)
    if not here: raise SystemExit('no device is connected: "adb devices" lists none')
    there = {devices.name(serial): serial for serial in here}
    if not asked:
        if len(here) > 1 and not without: raise SystemExit('several devices are connected; say which with -d, or -d all: ' + ', '.join(there))
        asked = ['all']
    if 'all' in asked: asked = list(there)
    found = {}
    for d in asked:
        if d in devices.part('groups'): found.update({name: there[name] for name in devices.inside(d) if name in there}); continue
        serial, _, name = d.partition('=')
        if serial in devices.part('devices') and not devices.is_here(serial, here): continue
        serial = there.get(serial, serial)
        if serial not in here: raise SystemExit(f'{d} is not connected; connected: ' + ', '.join(there))
        found[name or devices.name(serial)] = serial
    found = {name: serial for name, serial in found.items() if serial not in without}
    if not found and without: raise SystemExit('no device is left: --exclude-devices leaves out all that were asked for')
    if not found: raise SystemExit(f"nothing of {', '.join(asked)} is connected; connected: " + ', '.join(there))
    return {re.sub(r'\W+', '-', name): serial for name, serial in found.items()}


def last_run(a):
    """What came of each test the last time, {(device, test): result}. When that run was cut off, from what it had
    told until then. The devices and options are taken over too, unless others were given."""
    points = cases.points(a.out)
    if points is None: raise SystemExit(f'there are no results yet to go on from ({a.out})')
    if not points or 'jobs' not in points[0]: raise SystemExit('the last run did not get far enough to go on from')
    jobs = points[0]['jobs']
    a.device = a.device or [f"{job['serial']}={name}" for name, job in jobs.items()]
    was = points[0]['options']
    a.given = {**was.pop('given', {}), **a.given}
    # the run keeps some options under other names than the command line's (only_failed is --recheck-failed);
    # one it doesn't know at all is left out and said, rather than stopping --again
    named = {'only_failed': 'recheck_failed'}
    for k, v in was.items():
        if not hasattr(a, named.get(k, k)): print(f'the last run had an option this driver does not know ({k}): left out', flush=True); continue
        setattr(a, named.get(k, k), getattr(a, named.get(k, k)) or v)
    results = Path(a.out, 'results.json')
    if points[-1].get('event') == 'done' and results.exists():
        before = {(d['device'], t['name']): t for d in json.loads(results.read_text(encoding='utf8'))['devices'] for t in d['tests']}
    else:
        print('the last run was cut off: this goes on from there')
        a.cut_off = True
        before = {at: {'passed': True} for at in cases.through(points)}
    for name, job in jobs.items():
        for t in (t for fix in points if fix.get('event') == 'fixed' for t in fix.get('add', [])):
            if name in t.get('devices', [name]): job['tests'].append({k: t[k] for k in ('file', 'values', 'sideways')})
    # what was taken out again, or left out, doesn't come back
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    for name, job in jobs.items(): job['tests'] = [t for t in job['tests'] if Job(**t).name in has.get(name, [Job(**t).name])]
    # those a device never came to have no result
    for name, job in jobs.items():
        for told in job['tests']: before.setdefault((name, Job(**told).name), {'passed': False, 'step': 1, 'kept': {}})
    a.last = {name: [Job(**told) for told in job['tests']] for name, job in jobs.items()}
    return before


def fixes_in(out):
    """What --fixed told the run. A line that is only half there yet is left for the next look."""
    return disk.json_lines(Path(out, FIXES))


def tell_run(a, what, jobs, more):
    """Leaves a message for the run that is going on, once the tests in it are in order."""
    points = cases.points(a.out)
    load.cache_clear()
    its = project.Project(points[0]['options']['project'])
    wrong = [*its.mistakes()]
    for job in jobs: wrong += mistakes(job.file, its, {*points[0]['options']['given'], *a.given, *job.values})
    if wrong: raise SystemExit('the run was told nothing:\n' + '\n'.join(dict.fromkeys(wrong)))
    # several of these can be given at the same moment: each line goes in whole, one after the other
    disk.append_json(Path(a.out, FIXES), {'tests': [], 'install': a.install, 'recheck': a.recheck, 'only_failed': a.recheck_failed, 'add': [], 'next': False, 'devices': [], **more})
    if not taken(a.out): return False
    if jobs: print(f'{what}: ' + ', '.join(job.name for job in jobs))
    waits = cases.paused(points)
    if jobs and waits: print(f"paused, so not before --resume: {', '.join(waits)}")
    return True


def taken(out):
    """Whether the run took what was told last. It may end in just that moment, or have been cut off a moment ago."""
    told = len(fixes_in(out))
    while True:
        points = cases.points(out) or []
        if sum(p.get('event') == 'fixed' for p in points) >= told: return True
        if not cases.running(out, points): return False
        time.sleep(.5)


def jobs_of(points):
    """All tests of a run, {name: Job}."""
    told = [t for its in points[0]['jobs'].values() for t in its['tests']] + [t for p in points if p.get('event') == 'fixed' for t in p.get('add', [])]
    return {job.name: job for job in (Job(**{k: t[k] for k in ('file', 'values', 'sideways')}) for t in told)}


def fixed(a):
    """Tells the run that is going on that what failed has a fix: in a test, the project, or the app (--install)."""
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on: --again does what did not pass')
    last = {}    # also of a test that is still going on, when something in it went wrong already
    for p in points:
        if p.get('event') == 'ends' or p.get('result') in ('FAIL', 'STUCK'): last[p['device'], p['test']] = p['result']
    failed = {test for (_, test), result in last.items() if result != 'passed'}
    jobs = jobs_of(points)
    chosen_ones = sorted(n for n in failed if not a.fixed or n in a.fixed or Path(jobs[n].file).stem in a.fixed)
    if not chosen_ones: raise SystemExit('none of these has failed so far; failed: ' + (', '.join(sorted(failed)) or 'nothing'))
    if not tell_run(a, 'each device does again, after the test it is in', [jobs[n] for n in chosen_ones], {'tests': chosen_ones}):
        raise SystemExit('the run ended just then: --again does what did not pass')


def add(a, asked):
    """Gives the run that is going on more tests. What a device has already it doesn't get twice; one that wasn't in the run
    joins it. False when the run ended meanwhile."""
    points = cases.points(a.out)
    start, folder = points[0], points[0]['options']['project']
    if a.project and Path(a.project).resolve() != Path(folder).resolve():
        raise SystemExit(f'a run of {Path(folder).name} is going on there: wait for it, or give this one a folder of its own with --out')
    if a.first != '1': raise SystemExit('--from goes with the start of a run')
    if any(SECRET.search(k) for k in a.given): raise SystemExit('a password goes with the start of a run, or into the environment before it: what is added is written down')
    lists = Lists(project.Project(folder).folder).add(asked)
    if lists.wrong: raise SystemExit('\n'.join(lists.wrong))
    own = {k: v for k, v in a.given.items() if start['options']['given'].get(k) != v}
    for job in lists.jobs: job.sideways, job.values = job.sideways or a.sideways, {**own, **job.values}

    there = {name: job['serial'] for name, job in start['jobs'].items()}
    without = excluded(a.exclude, folder)
    names = a.device or lists.devices
    use = {name: there[name] for name in names or there if name in there}
    if others := [d for d in names if d not in there]:
        called = {serial: name for name, serial in there.items()}
        use.update({called.get(serial, name): serial for name, serial in chosen(others, folder, without).items()})
    use = {name: serial for name, serial in use.items() if serial not in without}
    if not use: raise SystemExit('no device is left: --exclude-devices leaves out all of them')
    if missing := [d for d in absent(names, folder, without) if d not in use]: print(f"not connected, so not tested: {', '.join(missing)}")

    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    begun = {(p['device'], p['test']) for p in points if p.get('event') in ('begins', 'ends')}
    # with --next one that still waits is moved up
    had = lambda name, job: (name, job.name) in begun or not a.next and job.name in has.get(name, [])
    its, devices = project.Project(folder), inventory.Devices(folder)
    its.app    # reads the project's own steps, which say what they need
    for name, serial in use.items():
        if old := [job.name for job in lists.jobs if had(name, job)]: print(f"{name} has already: {', '.join(old)}")
        for job in lists.jobs:
            if why := devices.why_not(serial, job.file, its): print(f'{name} leaves out {job.name}: {why}')
    gets = {job.name: [name for name, serial in use.items() if not had(name, job) and not devices.why_not(serial, job.file, its)] for job in lists.jobs}
    jobs = [job for job in lists.jobs if gets[job.name]]
    if not jobs: print('nothing was added; --fixed does again what failed'); return True
    joins = {name: serial for name, serial in use.items() if name not in there and any(name in d for d in gets.values())}
    if joins: print(f"joins the run: {', '.join(joins)}")
    # the run works with the environment it was started in: what was set since doesn't reach it
    new = {name: os.environ.pop(name) for name in its.settings if name in os.environ and name not in start.get('settings', its.settings)}
    lacks = {job.name: wrong for job in jobs if new and (wrong := [m for m in mistakes(job.file, its, {*start['options']['given'], *job.values}) if any(n in m for n in new)])}
    os.environ.update(new)
    if lacks: raise SystemExit(f"nothing was added: {', '.join(lacks)} needs {', '.join(sorted(n for n in new if any(n in m for wrong in lacks.values() for m in wrong)))}, set since the run was started. Start it when the run is over")
    what = {'next': a.next, 'joins': joins, 'add': [{**job.told(), 'name': job.name, 'title': job.title(), 'devices': gets[job.name]} for job in jobs]}
    return tell_run(a, 'comes next' if a.next else 'added to the run that is going on', jobs, what)


def remove(a):
    """Takes tests out of the run that is going on, those a device didn't begin yet or has to check again. Nothing else notices."""
    points = cases.points(a.out)
    if not cases.running(a.out, points): raise SystemExit('no run is going on')
    has = next((p['of'] for p in reversed(points) if 'of' in p), {})
    names = list(has) if a.device in (None, ['all']) else a.device
    if unknown := [d for d in names if d not in has]: raise SystemExit(f"{', '.join(unknown)} is not in this run; its devices: {', '.join(has)}")
    if a.exclude:
        without = excluded(a.exclude, points[0]['options']['project'])
        names = [d for d in names if points[0]['jobs'][d]['serial'] not in without]
        if not names: raise SystemExit('no device is left: --exclude-devices leaves out all of them')
    begun = {(p['device'], p['test']) for p in points if p.get('event') in ('begins', 'ends')}
    asked, known = set(a.remove), {test for d in has for test in has[d]}
    # a test by its name takes all its variations; a list, what is in it
    lists = Lists(project.Project(points[0]['options']['project']).folder)
    for name in a.remove:
        if not any(name in (test, test.split(' (')[0]) for test in known): asked |= {job.name for job in lists.add([name]).jobs}
    meant = {test for test in known if test in asked or test.split(' (')[0] in asked}
    again = {p['device']: p['tests'] for p in points if p.get('event') == 'owes'}    # as it stood last
    waits = {d: [test for test in has[d] if test in meant and ((d, test) not in begun or test in again.get(d, {}))] for d in names}
    for d in names:
        if done := [test for test in has[d] if test in meant and test not in waits[d]]: print(f"{d} has begun or done already, which stays: {', '.join(done)}")
    if not any(waits.values()): print('nothing was taken out' + ('' if meant else f"; waiting are {', '.join(sorted(t for d in names for t in has[d] if (d, t) not in begun)) or 'none'}")); return
    gone = sorted({test for tests in waits.values() for test in tests})
    if not tell_run(a, '', [], {'remove': gone, 'devices': [d for d in names if waits[d]]}): raise SystemExit('the run ended just then')
    for d, tests in waits.items():
        if new := [t for t in tests if (d, t) not in begun]: print(f"taken out on {d}: {', '.join(new)}")
        if old := [t for t in tests if (d, t) in begun]: print(f"not checked again on {d}: {', '.join(old)}")


def pause(a, on):
    """Lets the devices of the run that is going on rest after the test each is in, or (not on) go on with what is left."""
    points = cases.points(a.out)
    has = points[0]['jobs']
    names = list(has) if a.device in (None, ['all']) else a.device
    if unknown := [d for d in names if d not in has]: raise SystemExit(f"{', '.join(unknown)} is not in this run; its devices: {', '.join(has)}")
    was = cases.paused(points)
    change = [d for d in names if (d in was) != on]
    if not change: print('paused already' if on else 'nothing is paused'); return
    everything = set(names) == set(has)    # also devices that join meanwhile
    if not tell_run(a, '', [], {'pause': on, 'devices': [] if everything else change}): raise SystemExit('the run ended just then')
    if not on: print(f"goes on: {', '.join(change)}"); return
    now = {}
    for p in points:
        if p.get('event') == 'begins': now[p['device']] = p['test']
        elif p.get('event') in ('ends', 'left'): now.pop(p['device'], None)
    for d in change: print(f'{d} ' + (f'ends {now[d]} first, then it is paused' if d in now else 'is paused'))
    print('--resume goes on with the rest, also after this run was ended')


def brief(a):
    """Everything to start with. The lists are made from what is there, so they are never out of date."""
    its = project.Project(a.project)
    its.app    # reads the project's own steps
    print((HERE / 'BRIEF.md').read_text(encoding='utf8'))
    print(f'PROJECT {its.said.get("name") or its.folder.name} ({its.folder})\n\nTESTS')
    for path in sorted((its.folder / 'tests').glob('*.yaml')):
        try: print(f'  {path.stem}: {load(path)["name"]}')
        except Exception as e: print(f'  {path.stem}: not in order: {type(e).__name__}')
    print('\nLISTS')
    for path in sorted((its.folder / 'lists').glob('*.yaml')): print(f'  {path.stem}: {(load(path) or {}).get("name", "")}')
    print('\nSTEPS (what a step is given, then its options; = has a value already)')
    for name, do in sorted(steps.STEPS.items()):
        given, *options = list(inspect.signature(do).parameters.values())[1:]
        shown = ', '.join(o.name.replace('_', ' ') + ('' if o.default is o.empty else '=') for o in options)
        about = (do.__doc__ or '').strip().split('\n')[0]
        print(f'  {name}' + ('' if given.name == '_' else f': {given.name}') + (f'  ({shown})' if shown else '') + (f'  {about}' if about else ''))
    print('\nMODULES\n' + '\n'.join(modules.told()))
    if its.out_of_order: print(f'  app.py of the project: OUT OF ORDER: {its.out_of_order}')
    print('\n' + inventory.report(its))
    print('\nOPEN\n' + ('\n'.join(line(x) for x in ToDo(a.out, {}).items) or 'nothing'))


def setup(a):
    new = inventory.add_connected()
    if new: print(f"written down in {inventory.FILE}: {', '.join(new)}\n")
    print(inventory.report(project.Project(a.project)))


def check_sanity(a):
    its = project.Project(a.project)
    to = None
    if a.map:
        to = [load_step(x) for x in a.to or []] or its.map.pages.get(a.map, {}).get('to')
        if not to: raise SystemExit(f'"{a.map}" is not in the map yet: say how it is opened, such as --to "start point" "tap: Settings"')
        its.map.pages.setdefault(a.map, {})['to'] = to
    wrong = [*its.mistakes(), *sanity.mistakes(its)]
    if wrong: raise SystemExit('nothing was looked at:\n' + '\n'.join(wrong))
    devices = chosen(a.device, its.folder, excluded(a.exclude, its.folder)) if a.device or a.exclude or a.map else {}
    if devices and cases.running(a.out, cases.points(a.out)): raise SystemExit('a run is going on, and this would open pages in the middle of its tests: wait for its end' + ('' if a.map else ', or leave out -d'))
    app = a.app or its.app_id()
    if a.map: raise SystemExit(sanity.add_page(its, a.map, to, devices, a.out, app))
    if devices and not its.map.pages: raise SystemExit('there is no map yet: begin with run.py --map "First page" --to "start point"')
    raise SystemExit(sanity.run(its, devices, a.out, app, a.update))


def load_step(written):
    """A step as it is written in a test, from the command line."""
    try: step = yaml.safe_load(written)
    except yaml.YAMLError as e: raise SystemExit(f'--to: {written} is no step: {" ".join(str(e).split())}')
    if not isinstance(step, (str, dict)) or not step: raise SystemExit(f'--to: {written} is no step')
    return step


def look(its, serial):
    """Prints what is on the screen, as a test can name it."""
    with tempfile.TemporaryDirectory() as out:
        device = its.app(serial, its.app_id(), out, None, its)
        s = device.still()
        print(f'{s.pkg}, {s.W} x {s.H}; the driver takes it for: {device.where()}')
        for n in s.nodes:
            if n.label: print(f"  {n.label!r}" + ('  (a field)' if n.cls == 'EditText' else '  (can be tapped)' if n.target() and n.target().on('clickable') else ''))


def make_app():
    """Builds the app, with the command under "build" in devices.yaml. Nothing is run or told when that fails."""
    command, began = os.environ.get('SCREEN_DRIVER_BUILD'), time.time()
    if not command: raise SystemExit('--build needs the command that builds the app: "build" in devices.yaml')
    print('building the app', flush=True)
    # the devices go first: emulators on the same PC miss what a test waits for when a build takes all of it
    low = {'creationflags': subprocess.BELOW_NORMAL_PRIORITY_CLASS} if os.name == 'nt' else {'preexec_fn': lambda: os.nice(10)}
    done = subprocess.run(command, shell=True, **low, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf8', errors='replace')
    if done.returncode:
        said = [x[:300] for x in done.stdout.splitlines() if x.strip()]
        wrong = [x for x in said if re.match(r'e: |error\b|.*\berror:|FAILURE|\* What went wrong', x)]
        raise SystemExit('the app was not built, so nothing was run or told:\n' + '\n'.join(wrong[:15] or said[-15:]))
    print(f'built in {time.time() - began:.0f} s')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('tests', nargs='*', help='tests and lists of tests, by name or as files; or all')
    p.add_argument('-p', '--project', help='the folder with project.yaml, when there are several')
    p.add_argument('-s', '--set', metavar='NAME=value', nargs='+', action='extend', default=[], help='values for the tests, over those they have')
    p.add_argument('--setup', action='store_true', help='write the connected devices down in devices.yaml, and say what is there to test with and what is missing')
    p.add_argument('--new', metavar='FOLDER', help='make a new project to start from')
    p.add_argument('--look', action='store_true', help='print what is on the screen now, as a test can name it')
    p.add_argument('-d', '--device', nargs='+', action='extend', help='all, or devices by name or serial (SERIAL=NAME names one)')
    p.add_argument('-x', '--exclude-devices', dest='exclude', nargs='+', action='extend', metavar='DEVICE',
                   help='leave these alone, by name, group or serial, whatever -d or a list says; without -d: all the others')
    p.add_argument('--fast', action='store_true', help='stop on all devices at the first check that does not pass')
    p.add_argument('-v', '--verbose', action='store_true', help='print every check as it comes, not only the to-do list and the result')
    p.add_argument('--again', action='store_true', help='only what did not pass the last time, where it did not')
    p.add_argument('--fixed', nargs='*', metavar='TEST', help='tell the run that is going on that these tests (or all that failed) have a fix: '
                   'each device does them again after the test it is in')
    p.add_argument('--add', nargs='+', metavar='TEST', help='give the run that is going on more tests or lists, as starting them does, too. -d: only these devices, also such as are not in it yet')
    p.add_argument('--remove', nargs='+', metavar='TEST', help='take tests or lists out of the run that is going on, where they have not begun yet. -d: only on these devices')
    p.add_argument('--pause', action='store_true', help='let each device end the test it is in, then wait. -d: only these devices')
    p.add_argument('--resume', action='store_true', help='go on after --pause with what is left, or with a run that was cut off. -d: only these devices')
    p.add_argument('--next', action='store_true', help='tests that join a run: before those that are still to come, not after them')
    p.add_argument('--wait', action='store_true', help='say nothing until something new did not pass or the run is over; then tell all about it')
    p.add_argument('--brief', action='store_true', help='start here: how to work with this on one page, with the tests, steps and devices there are')
    p.add_argument('--why', nargs='*', metavar='TEST', help='all about what did not pass: what was done, the screen, the log')
    p.add_argument('--install', action='store_true', help='first put the newest version of the app on each device, with the command under "install" in devices.yaml')
    p.add_argument('--recheck', nargs='?', type=int, const=1, metavar='TIMES', help='what passes after a fix has to pass once more at the end, or so many '
                   'times; with --install also all that passed with the app before (that always has to once)')
    p.add_argument('--recheck-failed', action='store_true', help='after a fix with --install, check again only what had failed, not all that had passed: '
                   'sooner done, but it does not say whether the new app broke something else. For the whole run, or with --fixed')
    p.add_argument('--build', action='store_true', help='first build the app, with the command under "build" in devices.yaml, then --install')
    p.add_argument('--report-html', action='store_true', help='write a report for people when the run is over: one page, in the folder reports. '
                   'Without tests: of the last run')
    p.add_argument('--report-json', action='store_true', help='the same report for programs; both can be given')
    p.add_argument('--from', dest='first', default='1', help='start each test at this step, or "failed": where it failed')
    p.add_argument('--stay', action='store_true', default=os.environ.get('SCREEN_DRIVER_STAY') == '1',
                   help="don't restart the app for each test: look where it is, and go to the start from there")
    p.add_argument('--sideways', action='store_true', help='with the devices turned on their side')
    p.add_argument('--autopilot', action='store_true', help='nobody is there: also restart real devices that are frozen, and go on with a run that was cut off')
    p.add_argument('--no-restart', dest='restart', action='store_false', help='never restart a frozen or slow device')
    p.add_argument('--check', action='store_true', help='only check the test files, without a device')
    p.add_argument('--sanity', action='store_true', help='can the driver find its way around the app, and where can\'t it? The words the tests look for are compared '
                   'with the app\'s own, without a device; with -d the pages of the map are opened and compared with it, too')
    p.add_argument('--update', action='store_true', help='with --sanity: what is there now becomes the map. The map takes what it sees for right, so read what --sanity says first: a page that is broken now would count as it should be')
    p.add_argument('--map', metavar='PAGE', help='open a page, write what is on it into the project\'s map.yaml, and say what can be tapped there')
    p.add_argument('--to', nargs='+', metavar='STEP', help='with --map: the steps that open the page, such as --to "open page: Home" "tap: Settings"; not needed for one that is in the map')
    p.add_argument('--core', nargs='?', const='', metavar='now', help='the run that is going on takes the driver\'s code as it is now: each device ends the test it is in first. '
                   '"--core now": they stop where they are, and do that test again from its start. Code that can not run is refused')
    p.add_argument('--core-check', action='store_true', help=argparse.SUPPRESS)    # see core.trial()
    p.add_argument('--carry-on', action='store_true', help=argparse.SUPPRESS)    # see carry_on(): given by the launcher only
    p.add_argument('--carry-back', action='store_true', help=argparse.SUPPRESS)    # with it: the new core failed, the old one goes on
    p.add_argument('--app', help='the app ID to test')
    p.add_argument('--out', default=str(HERE / 'out'), help='the folder for results and pictures, instead of out')
    a = p.parse_args()
    sys.stdout.reconfigure(encoding='utf8')
    if a.core_check: core.check(); return
    a.given = {}
    for pair in a.set:
        name, is_, value = pair.partition('=')
        if not is_: raise SystemExit(f'--set takes NAME=value, not {pair}')
        a.given[name] = value
    a.last = {}
    if a.carry_on:    # before all else: what the command line says beside it was done when the run began
        a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
        code = carry_on(a)
        if code != core.HANDOVER: write_reports(a)
        raise SystemExit(code)
    if a.pause and a.resume: raise SystemExit('--pause or --resume, not both')
    if (a.pause or a.resume) and (a.tests or a.again or a.fixed is not None or a.add or a.remove or a.exclude):
        raise SystemExit('--pause and --resume are given by themselves, or with -d for some of the devices')
    if a.pause or a.resume:
        told = cases.points(a.out)
        if cases.running(a.out, told): pause(a, a.pause); return
        # nothing to do is no mistake: it is said, and that is all
        if a.pause: print('no run is going on, so there is nothing to pause'); return
        if not told: print('nothing is paused: there was no run yet'); return
        if told[-1].get('event') == 'done': print('nothing is paused: the last run is over; --again does what did not pass'); return
        a.again = True    # the run is gone: what it wrote down is enough to go on from
    inventory.Devices(its_folder(a)).to_environment()
    if a.recheck is not None and not 0 <= a.recheck <= MOST_RECHECKS: raise SystemExit(f'--recheck takes how many times, {MOST_RECHECKS} at most; for more, start it again')
    a.install = a.install or a.build
    if a.install and not os.environ.get('SCREEN_DRIVER_INSTALL'): raise SystemExit('--install needs a command with {serial} in it: "install" in devices.yaml')
    if a.build and not os.environ.get('SCREEN_DRIVER_BUILT'): make_app()
    if a.core is not None: swap_core(a); return
    if a.exclude and (a.fixed is not None or a.wait or a.why is not None or a.new or a.brief or a.setup):
        raise SystemExit('--exclude-devices goes with the start of a run, --look, --add or --remove')
    a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
    if a.reports and (a.fixed is not None or a.add or a.remove or a.wait or a.why is not None or a.new or a.brief or a.setup or a.look or a.check):
        raise SystemExit('--report-html and --report-json go with the start of a run, or by themselves for the last one')
    if a.reports and not a.tests and not a.again: write_reports(a); return
    if a.fixed is not None: fixed(a); return
    if a.remove: remove(a); return
    if a.add:
        if not cases.running(a.out, cases.points(a.out)): raise SystemExit('no run is going on: start one with these tests')
        if not add(a, a.add): raise SystemExit('the run ended just then: start one with these tests')
        return
    if a.wait: raise SystemExit(cases.wait(a.out))
    if a.why is not None: print(cases.why(a.out, a.why)); return
    if a.new: project.make(a.new); return
    started_with = a.project or os.environ.get('SCREEN_DRIVER_PROJECT')
    a.project = None if a.again and not started_with else project.find(started_with, HERE).resolve()
    if a.brief: brief(a); return
    if a.setup: setup(a); return
    if a.update and not (a.sanity and (a.device or a.exclude)): raise SystemExit('--update goes with --sanity and -d: the map is made from what is on a device')
    if a.sanity or a.map: check_sanity(a); return
    if not (a.check or a.look) and cases.running(a.out, cases.points(a.out)):    # one run in a folder: what comes meanwhile joins it
        if a.again: raise SystemExit('a run is going on: --fixed does again what failed in it, --add gives it more')
        if a.tests and add(a, a.tests):
            if a.reports: print('a report of the whole run, when it is over: run.py ' + ' '.join(f'--report-{kind}' for kind in a.reports))
            return
    # a new run: from a snapshot of the driver's code, which stays the same for the run however the files are changed
    if not CORE and not (a.check or a.look): raise SystemExit(from_snapshot(a))
    planned = plan(a)
    if not planned: return
    code = run(*planned)
    if code == core.HANDOVER: raise SystemExit(code)    # it goes on in another core: the launcher starts that one
    write_reports(a)
    raise SystemExit(code)


def write_reports(a):
    """Those asked for, of the last run in the folder. What goes wrong here doesn't change what the run came to."""
    if not a.reports: return
    points = cases.points(a.out)
    if not points: raise SystemExit('there is no run to report on')
    folder = points[0].get('options', {}).get('project')
    try: name = project.Project(folder).said.get('name') or Path(folder).name
    except (Exception, SystemExit): name = 'The app'    # moved or changed since
    try:
        for path in report.write(a.out, name, a.reports): print(f'report: {path}', flush=True)
    except OSError as e: print(f'the report could not be written: {e}', flush=True)


def its_folder(a):
    """The project this is about, before anything is done: the last run's for what goes on with that one. None when it
    isn't clear, which is said where it matters."""
    points = cases.points(a.out) if a.fixed is not None or a.add or a.remove or a.again else None
    if points and not a.project: return points[0].get('options', {}).get('project')
    try: return project.find(a.project or os.environ.get('SCREEN_DRIVER_PROJECT'), HERE)
    except SystemExit: return None


def changed_since(out):
    """What is another version now than at the end of the last run (its manifest): for a run that goes on from it."""
    m = disk.read_json(Path(out, MANIFEST), {})
    if not isinstance(m, dict) or not m.get('cores'): return []
    said, was = [], m['cores'][-1]['core']
    if CORE and was and was != CORE: said.append(f'the driver code is another one than at the end of the last run: {CORE}, then {was}')
    now = {file.stem: version for file, version in modules.ids.items()}
    then = {}
    for mine in m.get('devices', {}).values(): then.update(mine.get('modules') or {})
    for name in sorted({*now, *then}):
        if now.get(name) != then.get(name):
            said.append(f"the module {name} is another version than at the end of the last run: {now.get(name) or 'gone'}, then {then.get(name) or 'not there'}")
    return said


def plan(a):
    """What to run where: ([(serial, device, [(test, first step, kept)])], the options). None when there is nothing to do."""
    a.cut_off = False
    before = {}    # (device, test) -> its last result
    if a.again or a.first != '1': before = last_run(a)
    its = project.Project(a.project)
    if a.again:
        for said in changed_since(a.out): print(said, flush=True)
    lists = Lists(its.folder).add(a.tests)
    for k, v in lists.options.items():    # what the command line says counts more
        if k == 'restart': a.restart = a.restart and v
        else: setattr(a, k, getattr(a, k) or v)
    a.device = a.device or lists.devices
    for job in lists.jobs: job.sideways = job.sideways or a.sideways
    asked = lists.jobs or (list({job.name: job for jobs in a.last.values() for job in jobs}.values()) if a.again else [])
    lists.jobs = asked
    wrong = [*its.mistakes(), *lists.wrong] + [f'{its.folder / "app.py"}: it is out of order: {its.out_of_order}'] * bool(a.check and its.out_of_order)
    bad = {job.name: found for job in asked if (found := mistakes(job.file, its, {*a.given, *job.values}))}
    if wrong or a.check and bad or bad and len(bad) == len(asked):
        raise SystemExit('nothing was run:\n' + '\n'.join(dict.fromkeys([*wrong, *(x for found in bad.values() for x in found)])))
    if its.out_of_order: print(f'app.py is out of order, and what needs something of it fails: {its.out_of_order}', flush=True)
    for name, found in bad.items(): print(f'{name} is not in order, the others are run: ' + '; '.join(found), flush=True)
    if a.look:
        for name, serial in chosen(a.device, its.folder, excluded(a.exclude, its.folder)).items(): print(f'\n{name}:'); look(its, serial)
        return None
    if not asked:
        there = {kind: ', '.join(sorted(p.stem for p in (its.folder / kind).glob('*.yaml'))) for kind in ('tests', 'lists')}
        raise SystemExit(f"say which tests to run, or all\ntests: {there['tests'] or 'none'}\nlists: {there['lists'] or 'none'}")
    if a.check: print(f'{its.said.get("name") or its.folder.name}: {len(asked)} tests are in order'); return None
    asked.sort(key=Job.alone)    # those that wait for each other: last

    def on(device, job):
        was = before.get((device, job.name), {})
        first = int(was.get('step') or 1) if a.first == 'failed' else int(a.first)
        return replace(job, first=first, kept=was.get('kept', {}) if first > 1 else {})

    def to_do(device, serial):
        """With --again what didn't pass; with --install too, first that and then the rest: it passed with another app."""
        passed = lambda job: bool(before[device, job.name].get('passed'))
        may = [job for job in asked if not devices.why_not(serial, job.file, its)]
        if not a.again: return [on(device, job) for job in may]
        there = [job for job in may if (device, job.name) in before]
        return [on(device, job) for job in (sorted(there, key=passed) if a.install else [job for job in there if not passed(job)])]

    without = excluded(a.exclude, its.folder)
    devices = inventory.Devices(its.folder)
    starting = {}    # name: serial, of those started now
    for name in absent(a.device, its.folder, without):
        if not (command := devices.starter(name)) or not devices.serials(name): continue
        serial = devices.serials(name)[0]
        if not to_do(name, serial): continue    # nothing to do there: left as it is
        if why := health.launch(command): print(f'{name} is not running and could not be started: {why}', flush=True); continue
        starting[name] = serial
        print(f'{name} is not running: it is started, and joins the run once it is up', flush=True)
    try: use = chosen(a.device, its.folder, without)
    except SystemExit:
        if not starting: raise
        print(f"none of the devices is there yet: waiting for {', '.join(starting)} to come up (6 minutes at most)", flush=True)
        end_at = time.time() + 360
        while time.time() < end_at and not any(health.comes_up(serial, 4) for serial in starting.values()): pass
        try: use = chosen(a.device, its.folder, without)
        except SystemExit: raise SystemExit(f"nothing was run: {', '.join(starting)} did not come up in 6 minutes; look at their windows") from None
    starting = {name: serial for name, serial in starting.items() if serial not in use.values()}
    missing = absent(a.device, its.folder, without)
    if gone := [d for d in missing if d not in starting]: print(f"not connected, so not tested: {', '.join(gone)}", flush=True)

    left_out = {name: {job.name: why for job in asked if (why := devices.why_not(serial, job.file, its))} for name, serial in use.items()}
    for name, tests in left_out.items():    # said, or somebody looks for them in the results
        for why in dict.fromkeys(tests.values()): print(f"{name} leaves out {', '.join(t for t, w in tests.items() if w == why)}: {why}")
    jobs = [(serial, name, to_do(name, serial)) for name, serial in use.items()]
    jobs = [j for j in jobs if j[2]]
    later = {name: (serial, to_do(name, serial)) for name, serial in starting.items()}
    if not jobs and not later: print('everything passed the last time' if a.again else 'none of these can run on these devices: see devices.yaml, or run.py --setup'); return None
    return jobs, {'out': a.out, 'absent': missing, 'starting': later, 'app': a.app, 'fast': a.fast, 'stay': a.stay, 'given': a.given, 'autopilot': a.autopilot,
                  'install': a.install, 'recheck': a.recheck or 0, 'only_failed': a.recheck_failed, 'restart': a.restart, 'cut_off': a.cut_off, 'verbose': a.verbose, 'project': str(a.project)}


if __name__ == '__main__': main()
