# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The run: starts every device together, takes what they send and what commands tell it, writes it all down, and
ends with the results."""
import json
import multiprocessing
import multiprocessing.connection
import os
import threading
import time
import types
from pathlib import Path

import frame
from parts import association
from driver import cases, core, disk, health, home, modules, project
from driver.cases import SECRET
from driver.droid import Stuck
from running.history import History
from driver.home import CORE
from running.remedies import line, ToDo
from driver.valid import needs
from running.told import FIXES, LATER, fixes_in, instruction, put_off

from running import trial
from running.worker import QUIET, Worker

# frame.py: what it reads and writes, what it asks of the frame, and what a run holds (Run)
SPEAKS = {'told': 1, 'points': 1, 'frame': 2, 'run': 1}


MANIFEST = 'manifest.json'


def manifest_takes(m, point):
    """Takes one line of points.jsonl into the run's manifest: which driver code it ran in from when, and which version of
    each module, part and quirk each device used from when. Whether that changed anything."""
    e, at = point.get('event'), point.get('at', '')
    if e == 'started':
        m.clear()
        m.update(running=[{'from': at, **(point.get('running') or {})}], run=f"{point.get('run', '')} {at}", cores=[{'core': point.get('core', ''), 'from': at, 'how': 'started'}], refused=[], devices={})
    elif e == 'carried on':
        m['cores'].append({'core': point['core'], 'from': at, 'how': 'back, the new code failed' if point.get('back') else point.get('kind', '')})
        if point.get('running') and (m.get('running') or [{}])[-1].get('set') != point['running']['set']: m.setdefault('running', []).append({'from': at, **point['running']})
    elif e == 'running':
        if point['why']: m['refused'].append({'at': at, 'why': point['why']})
        else: m.setdefault('running', []).append({'from': at, 'set': point['set'], 'files': point['files']})
    elif e == 'core refused': m['refused'].append({'at': at, 'why': point['why']})
    elif e == 'core failed': m['refused'].append({'at': at, 'core': point.get('to', ''), 'why': point['why']})
    elif e == 'begins' and 'devices' in m:
        mine = m['devices'].setdefault(point['device'], {'modules': {}, 'changes': []})
        changed = False
        # the core it was in, too: with a core on trial not every device has the run's
        had, now = mine.get('core'), point.get('core')
        if had and had != now: mine['changes'].append({'at': at, 'core': 'driver', 'from': had, 'to': now})
        if had != now: mine['core'], changed = now, True
        # which version of each module, of each part the frame loads (frame.py) and of each quirk it used from when
        for kind, key in (('modules', 'module'), ('parts', 'part'), ('quirks', 'quirk')):
            had, now = mine.setdefault(kind, {}), point.get(kind) or {}
            for name in sorted({*had, *now}):
                was, then = had.get(name), now.get(name)
                if was and was != then: mine['changes'].append({'at': at, key: name, 'from': was, 'to': then or 'gone'})
            if had != now: mine[kind], changed = dict(now), True
        return changed
    else: return False
    return True


def cut_off(workers, cut):
    """Those of cut, {device: the test it was in when all were told to stop}, that really were stopped. One that came to
    its end in that same moment is not done again, and watch-out.py had it as the next one for good (24 Dec)."""
    def ended(w, test):
        last = next((t for t in reversed(w.result['tests']) if t['name'] == test), None)
        return last and not last['stopped'] and w.at != test
    done = {w.name for w in workers if ended(w, cut.get(w.name))}
    return {name: test for name, test in cut.items() if name not in done}


class Run:
    """A run that is going on. All it knows is in here, and none of it in the code: that is how the code can be changed
    in the middle of it, between two turns (frame.py, "the run's own packages"). What a new version of this adds to a run
    needs a value here, in the class, as a run that began before it has none; what it makes of the old ones, another "run" in SPEAKS."""
    taking = False    # whether it is at an instruction that it hasn't told of yet

    def __init__(self, jobs, options, carried=None):
        self.options, self.carried = options, carried
        self.out = Path(options['out'])
        self.out.mkdir(parents=True, exist_ok=True)
        core.watch_launcher()
        frame.start(self.out)    # versions.yaml: the parts as they are in this run's code, before any device starts
        self.starting = self.options.pop('starting', {})    # name: (serial, tests), of devices that were started and aren't up yet
        self.up = {}    # name: whether it came up
        for name, (serial, _) in self.starting.items():
            threading.Thread(target=lambda n=name, s=serial: self.up.__setitem__(n, health.comes_up(s, 360)), daemon=True).start()
        if not self.carried: before_run(jobs, self.options, self.starting)    # each module's before_run(): a Stuck there and nothing is run
        self.shared = multiprocessing.Semaphore(1), multiprocessing.Array('c', 200), multiprocessing.Event()
        self.workers = self.carried['workers'](self.shared) if self.carried else [Worker(serial, name, tests, self.options, self.shared) for serial, name, tests in jobs]
        self.flight = frame.swap_now(self.out, cases.points(self.out) or []) if self.carried else None    # the swap in flight, until it has settled
        self.swap = None    # a core that was asked for (run.py --core): {'core': its ID, 'now': whether the devices stop where they are}

    def begin(self, jobs, told):
        """Says that it began, or went on, and starts its devices. told: points.jsonl, open."""
        self.told = told
        self.manifest = {}
        if self.carried:
            for p in cases.points(self.out) or []: manifest_takes(self.manifest, p)

        self.todo = ToDo(self.out, project.Project(self.options['project']).advice, self.options['recheck'], carried=bool(self.carried))
        self.past = History(self.out, self.options['project'])
        self.said = self.carried['said'] if self.carried else set()
        # which program the run is, so a run killed from outside is known as gone at once (cases.gone); written before
        # the run says it began. The launcher, which lives through every change of core, or this program without one
        (self.out / 'alive').write_text(os.environ.get('SCREEN_DRIVER_LAUNCHER') or str(os.getpid()), encoding='utf8')
        if self.carried:
            self.tell({'event': 'carried on', 'at': time.strftime('%H:%M:%S'), 'core': CORE, 'running': home.running_versions(), 'from': self.carried['from'], 'kind': self.carried['kind'],
                  'back': self.carried.get('back', False),    # True: the new core could not take over, and this older one goes on
                  'again': {w.name: [t for t in self.carried['cut'].get(w.name, []) if t] for w in self.workers if self.carried['cut'].get(w.name)},
                  'left': {w.name: [job.name for job in w.left_to_do()] for w in self.workers if not w.over}})
            print(f"the run goes on with core {CORE}" + (' (the one it had before)' if self.carried.get('back') else ''), flush=True)
        else:
            self.todo.write()
            titles = {job.name: job.title() for *_, tests in jobs for job in tests}
            self.tell({'event': 'started', 'owes': True, 'speaks': home.formats(), 'running': home.running_versions(), 'frame': frame.id_of(Path(frame.__file__).read_bytes()), 'actions': association.versions(), 'run': time.strftime('%Y-%m-%d'), 'at': time.strftime('%H:%M:%S'), 'devices': [w.name for w in self.workers], 'absent': self.options['absent'], 'tests': titles,
                  'of': {w.name: [job.name for job in w.jobs] for w in self.workers}, 'core': CORE,
                  'jobs': {name: {'serial': serial, 'tests': [job.told() for job in tests]} for serial, name, tests in jobs},
                  'settings': [name for name in project.Project(self.options['project']).settings if name in os.environ],    # not what they are: see add()
                  'options': {**{k: self.options[k] for k in ('app', 'stay', 'autopilot', 'project', 'fast', 'recheck', 'only_failed', 'restart', 'verbose', 'cli', 'pause_after_stuck')},
                              'given': {k: v for k, v in self.options['given'].items() if not SECRET.search(k)}}})
            (self.out / FIXES).unlink(missing_ok=True)

        self.see_what_waits()
        self.fixes = self.carried['fixes'] if self.carried else 0    # how many were taken
        self.told_rest = False    # whether it was said that everything waits
        self.refusals = self.carried['refusals'] if self.carried else 0    # how many it told; one that came during a hand-over is told now
        if not self.carried: (self.out / 'core' / 'refused.jsonl').unlink(missing_ok=True)
        for w in self.workers:
            if self.carried: w.read = self.fixes
            if not w.over: w.start(w.left_to_do() if self.carried else None)

    def turn(self):
        """One look at all there is: what commands told it, what the devices sent. None while it goes on; its result code
        at its end, or core.HANDOVER when it goes on in another core."""
        if self.taking: self.fixes, self.taking = self.fixes - 1, False    # a new version of this broke at it: once more
        (self.out / 'alive').touch()    # for watch-out.py: without it this run was cut off
        for refused in disk.json_lines(self.out / 'core' / 'refused.jsonl')[self.refusals:]:
            self.refusals += 1
            self.tell({'event': 'core refused', 'at': refused['at'], 'why': refused['why'], 'core': CORE})
        for fix in fixes_in(self.out)[self.fixes:]:
            self.fixes += 1
            self.taking = True
            if fix.get('format', frame.FIRST) != SPEAKS['told']:    # written by a driver that writes them otherwise
                why = f"it is in format {fix.get('format', frame.FIRST)}, and this run reads {SPEAKS['told']}"
                print(f'an instruction was not taken: {why}', flush=True)
                self.tell({'event': 'not taken', 'at': time.strftime('%H:%M:%S'), 'why': why})
                continue
            if fix.get('core'): self.new_core(fix)
            take_fix(fix, self.workers, self.options, self.todo, self.fixes, tell=self.tell)
            if fix.get('on'):
                try: frame.trials(self.out, {w.name: w.core for w in self.workers if w.core})
                except OSError as e: print(f'(which device tries which core could not be written down: {e}; the run goes on)', flush=True)
            if 'pause' in fix or fix.get('joins'): self.told_rest = False
            self.see_what_waits()
        for w in self.workers:    # the others when they leave, after the test they are in
            if w.goes_on() and not self.swap: w.double_back()
        for name in [n for n in self.starting if n in self.up]:
            serial, tests = self.starting.pop(name)
            if not self.up[name]:
                print(f'{name} was started but did not come up in 6 minutes: look at its window. The run goes on without it', flush=True)
                continue
            self.workers.append(Worker(serial, name, tests, {**self.options, 'cut_off': False}, self.shared))
            self.workers[-1].read = self.fixes    # what --fixed said so far was about tests it hasn't done
            self.workers[-1].paused = bool(self.workers[:-1]) and all(w.paused for w in self.workers[:-1])
            self.options['absent'] = [d for d in self.options['absent'] if d != name]
            print(f'{name} is up and joins the run', flush=True)
            self.tell({'event': 'joined', 'at': time.strftime('%H:%M:%S'), 'device': name, 'serial': serial})
            self.who_does_what(time.strftime('%H:%M:%S'))
            if self.swap: self.workers[-1].over = True    # it begins in the new core
            else: self.workers[-1].start()
        busy = [w for w in self.workers if not w.over]
        if self.swap and not busy: return self.hand_over()    # a device still starting is watched for by the new core
        if not busy and self.starting: time.sleep(1); return None    # one is still starting
        if not busy:
            if all(not w.rests() or self.nobody_comes(w) for w in self.workers): return self.end()    # after looking for news once more: tests can be added until the end
            if not self.told_rest: self.told_rest = True; self.tell({'event': 'rests', 'at': time.strftime('%H:%M:%S')})    # for --wait
            time.sleep(1)
            return None
        ready = multiprocessing.connection.wait([w.pipe for w in busy], timeout=2)
        for w in busy:
            if w.pipe in ready: self.came(w)
            elif w.frozen(): self.lost(w, 'its emulator froze', jammed=True)
            elif w.hangs(): self.lost(w, f'it gave no sign for {QUIET // 60} minutes', jammed=True)
        self.settle()
        return None

    def nobody_comes(self, w):
        """Whether it waits because it was stuck the same way again and again, in a run that nobody looks after: then
        nobody will put it right, and the run ends without the rest of its tests (--again does them)."""
        return bool(self.options.get('autopilot')) and w.paused_itself

    def end(self):
        """The results, once there is nothing more to do."""
        # a device that did nothing in the core it was to try has nothing that would count otherwise
        result, code = finish(self.out, [{**w.result, 'rechecks': w.owed, 'trial': w.core if w.tried or w.out_of_it else ''} for w in self.workers], self.todo, self.options)
        if self.flight:
            try: frame.end_swap(self.out)
            except OSError: pass    # the next run doesn't obey it: it names this one
        self.tell({'event': 'done', 'at': time.strftime('%H:%M:%S'), 'result': result})
        return code

    def made_of(self):
        """The objects whose code is the run's own packages: a new version of those is their code from then on."""
        return [self, self.todo, self.past, *self.workers]

    def tell(self, line):
        if line.get('event') in ('fixed', 'not taken'): self.taking = False
        self.told.write(json.dumps(line, ensure_ascii=False) + '\n'); self.told.flush(); os.fsync(self.told.fileno())
        if manifest_takes(self.manifest, line):    # for the report, --resume and anybody who asks what ran where
            try: disk.write_json(self.out / MANIFEST, self.manifest, backup=True)
            except OSError as e: print(f'(the run manifest could not be written: {e}; the run goes on)', flush=True)

    def came(self, worker):
        """Takes what a device sent."""
        try:
            point = worker.pipe.recv()
            took = (point.get('whole') or {}).get('took') or {}
            point = worker.take(point)
        except (EOFError, OSError):
            self.lost(worker, 'its process ended by itself')
            return
        if point.get('event') == 'skips':
            worker.jobs = [job for job in worker.jobs if job.name != point['test']]
            self.who_does_what(point['at'])
            return
        if 'event' not in point:
            self.todo.take(point)
            what = point['test'], point['check']
            if point['result'] != 'PASS' and what not in self.said:    # at once, so that it can be looked into while the rest goes on
                self.said.add(what)
                print(f"{line(self.todo.find(*what))}\n    {point['picture']}", flush=True)
        elif point.get('result') == 'passed': self.todo.passed(point['test'], point['device'])
        if point.get('event') == 'module' and point['why'] not in self.said: self.said.add(point['why']); print(point['why'], flush=True)
        if point.get('event') == 'asks': print(f"{point['device']}: {point['why']}", flush=True)
        if point.get('event') == 'moved':    # a phone on Wi-Fi under another name: started again, it is that one
            worker.serial = worker.result['serial'] = point['serial']
            print(f"{point['device']} answers as {point['serial']} now", flush=True)
        for slow in self.past.take(point, took):
            print(slow, flush=True)
            self.tell({'event': 'slow', 'at': point['at'], 'device': point['device'], 'why': slow})
        self.tell(point)
        if point.get('event') == 'ends': self.see_what_waits()
        if point.get('event') == 'ends': self.see_what_is_owed(worker)
        if point.get('event') == 'ends': self.see_what_is_alike(worker, point['test'])
        if point.get('event') == 'left' and point['why'] and worker.core and worker.ran == worker.core and not self.swap:
            # it left with that core. When the app itself no longer opens, that says nothing of the core
            last = (worker.result['tests'] or [{}])[-1]
            if last.get('app_gone') != point['why']: worker.out_of_it = True; self.in_trouble(worker, trial.READY, point['why'])
        self.see_trials()
        if worker.goes_on() and not self.swap: worker.double_back()
        if self.options['verbose'] and 'event' not in point: print(in_words(point), flush=True)

    def who_does_what(self, at): self.tell({'event': 'of', 'at': at, 'of': {w.name: [job.name for job in w.jobs] for w in self.workers}})

    def see_what_is_owed(self, w):
        # a check that passed in a test that did not has to pass again with it
        failed = {t['name']: w.recheck for t in w.result['tests'] if not t['passed']}
        self.todo.owe(w.name, {**failed, **w.owed})
        if w.owed == w.told_owed: return
        w.told_owed = dict(w.owed)
        self.tell({'event': 'owes', 'at': time.strftime('%H:%M:%S'), 'device': w.name, 'tests': w.owed})

    def see_what_is_alike(self, w, title):
        """A device that got stuck in several tests in a row for the same reason (--pause-after-stuck) waits: the rest
        would only get stuck too. It is told as --pause tells it, so a run that goes on in another core reads it back.
        A core on trial is left to parts of its own (see_trials): there the driver may be what is wrong."""
        if w.paused or w.core or self.swap or not w.alike: return
        most = self.options.get('pause_after_stuck', 0)
        job = next((job for job in w.jobs if job.name == w.alike[-1]), None)
        try: most = home.outside('gather_flags').of_test(job.test(), self.options.get('cli', []))[0].get('pause_after_stuck', most) if job else most
        except (Exception, SystemExit): pass    # changed since, and out of order: the run's own counts
        if most < 1 or len(w.alike) < most: return
        why = f"{w.name} got stuck the same way in {' and '.join(w.alike)}: its state looks wrong"
        try: disk.append_json(self.out / FIXES, instruction(pause=True, devices=[w.name], itself=True, why=why))
        except OSError as e: print(f'{why}. It should wait, and that could not be written down yet: {e}', flush=True); return
        self.todo.paused(w.name, list(w.alike))
        w.alike = ()    # said once; after --resume it counts anew
        print(f"{why}. It waits after the test it is in, the others go on. Put it right, then: --fixed, and --resume -d {w.name}", flush=True)

    def lost(self, w, why, jammed=False):
        """Its process hangs, or ended by itself."""
        if self.swap: self.tell(w.halted(why)); return
        at, trying = w.at or trial.READY, w.core and w.ran == w.core
        self.tell(w.again(why, jammed=jammed))
        if trying: w.out_of_it = w.over; self.in_trouble(w, at, why)
        self.see_trials()

    def in_trouble(self, w, at, why):
        """Something went wrong that counts as trouble of the core on trial: said as it goes, once for each test."""
        if at in w.trouble: return
        w.trouble[at] = why
        print(f'{trial.said(w)}: {at}: {why}', flush=True)
        self.tell({'event': 'trial', 'at': time.strftime('%H:%M:%S'), 'device': w.name, 'core': w.core, 'trouble': len(w.trouble), 'of': w.fallback, 'in': at, 'why': why})

    def see_trials(self):
        """Whether a core on trial is in trouble, also when that shows only now that another device passed the same
        test; and a device goes back by itself when it was asked to (--fallback-after)."""
        if self.swap: return
        fine = {t['name'] for w in self.workers if not w.core for t in w.result['tests'] if t['passed']}
        for w in [w for w in self.workers if w.core and not w.falling]:
            for name, whole in w.tried.items():
                why = trial.trouble(whole, name in fine)
                if why: self.in_trouble(w, name, why)
            # one that can't go on at all would never come to more tests in trouble: it goes back now
            if not w.fallback or not (len(w.trouble) >= w.fallback or w.out_of_it): continue
            why = f"trouble in {len(w.trouble)} test{'s' if len(w.trouble) != 1 else ''}: {', '.join(w.trouble)}" + (', and it could not go on with it at all' if w.out_of_it else '')
            # told as a command tells it, so that a run that goes on in another core reads it back, and the device
            # hears of it after the test it is in
            try: disk.append_json(self.out / FIXES, instruction(core=CORE, back=True, on=[w.name], itself=True, why=why))
            except OSError as e: print(f'{w.name} should go back to core {CORE}, and that could not be written down yet: {e}', flush=True); continue
            w.falling = True

    def new_core(self, fix):
        """What an instruction about the core comes to: a trial on some devices, a way back, or the whole run."""
        now = time.strftime('%H:%M:%S')
        self.flight = frame.swap_now(self.out, cases.points(self.out) or []) or self.flight
        its = [w for w in self.workers if w.name in (fix.get('on') or [])]
        if fix.get('on') and not fix.get('back'):
            for w in its:
                stops = bool(fix.get('now')) and not w.over
                if stops:    # it stops at its next move, and puts back what its test took away
                    try: w.sign_to_stop().touch()
                    except OSError as e: stops = False; print(f'{w.name} could not be told to stop where it is ({e}): it ends its test first', flush=True)
                print(f"{w.name}: core {fix['core']} on trial from " + ('here on: it stops where it is' if stops else 'its next test on'), flush=True)
                self.tell({'event': 'trial', 'at': now, 'device': w.name, 'core': fix['core'], 'trouble': 0, 'of': fix.get('fallback') or 0, 'in': '', 'why': ''})
            return
        if fix.get('back'):
            for w in [w for w in its if w.core]:
                how = 'fell back' if fix.get('itself') else 'was taken back'
                again = [job.name for job in w.jobs if job.name in w.tried or job.name == w.at and w.trying()]
                print(f"{w.name}: trial core {w.core} {how} at {now}" + (f", after {fix['why']}" if fix.get('why') else '')
                      + (f". Done again in core {CORE}: {', '.join(again)}" if again else ''), flush=True)
                self.tell({'event': 'trial over', 'at': now, 'device': w.name, 'core': w.core, 'how': how, 'why': fix.get('why', ''), 'again': again})
            if fix['core'] == CORE and not self.swap: return
        if fix['core'] == CORE and not self.swap: print('the core that was asked for is the one this run has already', flush=True); return
        # going back while every device is leaving for another core: they go on in this one instead, in the same way
        self.swap = {'core': fix['core'], 'now': bool(fix.get('now')) or bool(self.swap and self.swap['now']),
                'cut': {**(self.swap['cut'] if self.swap else {}), **({w.name: w.at for w in self.workers if not w.over and w.at} if fix.get('now') else {})}}
        print(f"core {self.swap['core']} from now on: " + ('every device stops where it is; what it was in is done again, or goes on where it was when its steps stand by themselves' if self.swap['now']
              else 'each device ends the test it is in first'), flush=True)
        if self.swap['now']: self.shared[2].set()    # each device stops at its next move, and puts back what its test took away

    def settle(self):
        """Whether the swap in flight is through: every device it was for has begun a test in the core, or has none
        to do. A trial stays in flight until it goes on to all, or is taken back."""
        if not self.flight or self.swap or any(w.core for w in self.workers): return
        its = [w for w in self.workers if w.name in self.flight.get('devices', [])]
        if any(not w.over and w.on != CORE for w in its): return
        try: frame.end_swap(self.out)
        except OSError as e: print(f'the core swap has settled, but its lock could not be taken away: {e}', flush=True); return
        self.flight = None
        what = f'core {CORE} is on {"all " if len(self.workers) > 1 else ""}{len(self.workers)} device{"s" if len(self.workers) != 1 else ""}: the next swap can come'
        print(what, flush=True)
        self.tell({'event': 'swap settled', 'at': time.strftime('%H:%M:%S'), 'core': CORE, 'devices': [w.name for w in its], 'why': what})

    def see_what_waits(self):
        failed = [t['name'] for w in self.workers if not w.core for t in w.result['tests'] if not t['passed'] and not t['stopped'] and t['name'] not in w.due]
        later = sorted({name for name in failed if failed.count(name) > 1})
        if later != put_off(self.out): disk.write_json(self.out / LATER, later)

    def hand_over(self):
        """Every device has left: what the run still has to do goes on in the new core, started by the launcher."""
        later = {name: [serial, [job.told() for job in tests]] for name, (serial, tests) in self.starting.items()}
        disk.write_json(self.out / 'core' / 'next.json', {'core': self.swap['core'], 'now': self.swap['now'], 'at': time.strftime('%H:%M:%S'), 'starting': later})
        # for watch-out.py and any other reader: what kind of switch, from what to what, and what it cost
        self.tell({'event': 'core', 'at': time.strftime('%H:%M:%S'), 'from': CORE, 'to': self.swap['core'], 'now': self.swap['now'],
              'kind': 'now' if self.swap['now'] else 'between tests', 'cut': cut_off(self.workers, self.swap['cut']),
              'waiting': sorted(self.starting)})
        print(f"every device has left: the run goes on with the new core {self.swap['core']}", flush=True)
        return core.HANDOVER


def run(jobs, options, carried=None):
    """Starts all devices together; tells each check as it comes, and writes the results. jobs: (serial, name, tests).
    carried: a run that goes on in this core (see carry_on()), with what it knows already; its devices start from there.
    Ends with the run's result code, or core.HANDOVER when it goes on in another core (the launcher starts that one)."""
    it = Run(jobs, options, carried)
    # one writer: the devices send what they have to this process, which writes it down line by line, each on the disk
    # before the next. Readers take only whole lines (see disk.json_lines)
    with open(it.out / 'points.jsonl', 'a' if carried else 'w', encoding='utf8') as told:
        it.begin(jobs, told)
        return frame.go(it)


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
        if w.name in (fix.get('on') or []):    # a core on trial (running/trial.py), or the end of that
            if not fix.get('back'): w.try_core(fix['core'], fix.get('fallback'))
            elif w.core: w.leave_core()
        if 'pause' in fix and (not fix['devices'] or w.name in fix['devices']):
            w.paused, w.paused_itself = fix['pause'], bool(fix['pause'] and fix.get('itself'))
            if not fix['pause']: w.alike = ()    # put right, or tried again all the same: it counts anew
        # one that left in trouble stays away when what was told is for others; another app is for all of them
        if w.meant(fix) or fix['install'] or not w.away(): w.fixes.append(fix)
        w.take_named(fix)
        w.from_now(again, {x['test'] for x in todo.items if w.name in x['done']})
        if fix['install']: w.new_app(fix['only_failed'])
        w.more(fix['add'], fix['next'])
        if fix['install']: w.with_new_app(fix)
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


def in_words(p):
    """A point in one line: what and where, then why and the picture when it didn't pass."""
    said = f"{p['at']} {p['result']} [{p['device']}, Android {p['android']}] {p['test']} step {p['step']}: {p['check']}"
    if p['result'] == 'PASS': return said
    return f"{said}\n    why: {p['why'][:600]}\n    picture: {p['picture']}"


def finish(out, devices, todo, options):
    """The results of all devices in one file; the to-do list, and the same last line every time."""
    # a device that ended on another core than the others: what it found says something of that core, not yet of the app
    on_trial = {d['device']: d['trial'] for d in devices if d.get('trial')}
    checks = [c['result'] for d in devices if d['device'] not in on_trial for t in d['tests'] for c in t['checks']]
    failed, stuck = checks.count('FAIL'), checks.count('STUCK')
    whole = bool(checks) and not stuck and not on_trial and all(d['finished'] and not d['rechecks'] for d in devices)
    verdict = 'FAILED' if failed else 'PASSED' if whole else 'STUCK'
    path = out / 'results.json'
    try:
        disk.write_json(path, {'result': verdict, 'checks': len(checks), 'failed': failed, 'stuck': stuck, 'not_connected': options['absent'], 'on_trial': on_trial, 'to_do': todo.items,
                               'devices': devices}, backup=True, indent=2)
    except OSError as e: print(f'the results could not be written to {path}: {e}; what the run came to is in points.jsonl', flush=True)
    for d in devices:
        if not options['verbose'] and not d['why']: continue
        tests = ', '.join(f"{t['name']} {'passed' if t['passed'] else 'stopped' if t['stopped'] else 'did not pass'} "
                          f"({t['seconds']} s)" for t in d['tests'])
        print(f"{d['device']}: {tests or 'nothing'}{'; ' + d['why'] if d['why'] else ''}")
    if todo.items: print('all that was found:')
    for x in todo.items: print(line(x))
    for d in devices:
        if d['device'] not in on_trial: continue
        its = [c['result'] for t in d['tests'] for c in t['checks']]
        print(f"{d['device']} ended on the trial core {on_trial[d['device']]}, not on the others': its {len(its)} checks ({its.count('FAIL')} failed, {its.count('STUCK')} stuck) "
              'are not counted, and the run is not whole')
    trials = f" on-trial={','.join(on_trial)}" if on_trial else ''
    missing = f" not-connected={','.join(options['absent'])}" if options['absent'] else ''
    print(f"DONE {verdict} checks={len(checks)} failed={failed} stuck={stuck}{missing}{trials} results={path}", flush=True)
    return verdict, {'PASSED': 0, 'FAILED': 1, 'STUCK': 2}[verdict]
