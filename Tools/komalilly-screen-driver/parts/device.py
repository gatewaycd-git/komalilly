# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A device's own process: it gets the device ready, does its tests, and sends everything to the run as it happens."""
import json
import multiprocessing
import os
import re
import subprocess
import sys
import threading
import time
import traceback
from dataclasses import replace
from pathlib import Path

import frame
from driver import cases, health, inventory, modules, onward, private, project
from driver.droid import TOO_SLOW, Halted, Stuck
from driver.home import CORE, renewed
from driver.valid import mistakes, needs
from parts import quirks
from running.told import fixes_in, put_off

SPEAKS = {'points': 1, 'tests': 1, 'device': 1, 'frame': 2}    # frame.py: what it writes for the run, how it calls the tests part, and the frame



def own_flags(job, cli):
    """The flags a test gives for itself (gather_flags.py, as it is now), what is new about that file, and
    what was said about the flags. A test that
    gives none doesn't need them read; one whose flags can't be read is stuck, and only that one: done without them it
    would be another test."""
    if not job.test().get('flags'): return {}, '', []
    try: gather, news = renewed('gather_flags')
    except SystemExit as e: raise Stuck(f"the test's own flags can not be read: {e}") from None
    try: own, said = gather.of_test(job.test(), cli)
    except Exception as e: raise Stuck(f"the test's own flags can not be read: gather_flags.py went wrong: {type(e).__name__}: {e}") from e
    return own, news, said


def run_test(job, device, given, trouble=None):
    """One test, by the tests part in the version the run uses now (frame.py): a new one is taken at a test's start."""
    return frame.part('tests').run_test(job, device, given, trouble)


REST = 1200    # seconds after an emulator's restart in which it isn't restarted again for being worn out


class Halt:
    """Whether this device is to stop where it is: with the whole run (the event all devices share), or by itself
    (run.py --core now -d phone: the file the run puts into its folder)."""
    def __init__(self, stop, out): self.stop, self.sign = stop, Path(out, STOP)
    def is_set(self): return self.stop.is_set() or self.sign.exists()
    def set(self): self.stop.set()    # --fast, or the run is gone: that is for all of them

    def wait(self, secs):
        end = time.monotonic() + secs
        while not self.sign.exists():
            left = end - time.monotonic()
            if left <= 0: return self.stop.is_set()
            if self.stop.wait(min(.5, left)): return True
        return True


STOP = 'stop'    # running/worker.py puts it there and takes it away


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
            if not isinstance(getattr(device, 'quirks', None), quirks.Quirks):    # a project's own device class may not make them
                device.traits, device.quirks, said = quirks.for_device(device)
                for x in said: print(f'    {x}', flush=True)
            print(f'    {quirks.described(device.traits, device.quirks.names)}', flush=True)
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
    if getattr(device.ear, 'adb_ended', False): return 'adb itself ended during the test, and with it the way to a server on this computer'
    return None if health.answers(device.serial) else 'the device did not answer'


def work(name, start, shared, to_run):
    """One device's tests. Everything goes to to_run as it happens. start: serial, jobs, options, and whether its
    process ended before and this goes on from there; how many fixes each test had."""
    serial, jobs, options, again, fixed = start
    turn, holder, stop = shared
    out = Path(options['out'], name)
    out.mkdir(parents=True, exist_ok=True)
    stop = Halt(stop, out)
    if options['cut_off']: left_alone(out)
    if not again:
        for old in out.glob('*.png'): old.unlink()    # the last run's pictures
    private.know_serial(serial); private.know_values(options['given'])
    sys.stdout = sys.stderr = private.Log(out / 'log.txt', again)
    about = {'device': name, 'serial': serial, 'android': '', 'screen': '', 'app': ''}
    threading.Thread(target=stop_with_run, args=(stop,), daemon=True).start()

    def send(point):
        point = private.for_others(json.loads(json.dumps(point, default=str)))    # a module's step can keep anything
        try: to_run.send(point)
        except OSError: stop.set()    # the run is gone: nobody listens

    def tell(event, **more): send({'event': event, 'at': time.strftime('%H:%M:%S'), **about, **more})

    def now_at(d):
        """The device as get_ready() gave it; when it answers by another name now, that is its name from here on."""
        nonlocal serial
        if d.serial != serial:
            private.know_serial(d.serial)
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

        def got_to(t):    # so that a test that can go on does so, also when this process is gone in the middle of it
            tell('step done', test=t.name, step=t.at, kept=t.kept, took=t.took)

        def listen(): device.on_check, device.on_step = point, got_to
        listen()

        def turned(job):
            """Does the test, with the device on its side if that is wanted. A test's own flags (gather_flags.py) count
            for it, over a config's and under the command line's."""
            device.stay = options['stay']
            try:
                own, news_of_it, said = own_flags(job, options.get('cli', []))
                if news_of_it: print(f'\n{news_of_it}'); tell('module', why=news_of_it)
                for x in said: print(f'    {x}')
                device.stay = own.get('stay', options['stay'])
                with device.sideways(own.get('sideways', job.sideways)):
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
                listen()
                rested = time.monotonic()
            frame.part('tests')    # the version this test is done with: taken now, and told with its beginning
            # what comes before a test takes a moment (quirks, modules, its flags): one that was stopped meanwhile begins none (23 Dec)
            if stop.is_set(): raise Halted()
            its_steps, alone = job.test()['steps'], onward.stands(job.test())
            job.so_far = onward.stays(job.so_far, its_steps, about['app']) if alone else None
            if job.so_far: print(f"\n{job.name} goes on: {len(job.so_far['done'])} of its {len(its_steps)} steps are done")
            more = {'marks': onward.marks(its_steps), 'goes_on': (job.so_far or {}).get('done', [])} if alone else {}
            tell('begins', test=job.name, steps=len(its_steps), **more, core=CORE, modules={file.stem: version for file, version in modules.ids.items()},
                 parts=frame.in_use(), quirks=dict(getattr(device.quirks, 'versions', {})))
            given_up = options.get('given_up', {})    # see Worker.again()
            if job.name in given_up: wrong = [f'the tool itself hung or ended twice in this test: {given_up[job.name]}']
            else: wrong = mistakes(job.file, its, {*options['given'], *job.values, *job.kept, *(job.so_far or {}).get('kept', {})})
            # it can't be done, which is nobody else's business
            result = run_test(job, device, options['given'], Stuck('; '.join(wrong))) if wrong else turned(job)
            if wrong: result['modules'] = modules.wanted(needs(job.file, its).steps)
            trouble = None if wrong or result['passed'] or result['stopped'] else trouble_of(device, result)
            if trouble:    # it says nothing of the app: once more, on a device that is well
                tell('again', why=trouble, gave_up=False)
                device = now_at(get_ready(its, serial, out, stop, options, restart='slow' in trouble))
                for said in modules.join(device): tell('module', why=said)
                listen()
                job.first, job.kept = 1, {}
                # its restart is no reason to lose what passed before it
                job.so_far = onward.stays({**result, 'app': about['app']}, its_steps, about['app']) if alone else None
                device.patient = True
                result = turned(job)
                device.patient = False
            if alone: result['app'] = about['app']
            cut_off = result['stopped'] and all(c['result'] == 'PASS' for c in result['checks'])
            if result['passed'] or cut_off: failed.pop(job.name, None)
            else: failed[job.name] = replace(job, so_far=result if alone else None), result['modules']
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
            for said in quirks.renew(device): print(f'\n{said}'); tell('module', why=said)    # and quirks.yaml and quirks/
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
