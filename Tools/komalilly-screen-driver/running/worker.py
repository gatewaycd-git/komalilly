# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A device's process seen from the run: what it has sent, what it still has to do and in which order, and whether
it still gets on."""
import multiprocessing
import re
import time
from dataclasses import replace
from pathlib import Path

import frame
from driver import inventory, onward, project
from driver.home import CORE
from driver.lists import Job
from running import remedies
from running.pulse import Pulse

SPEAKS = {'device': 1, 'run': 1}    # frame.py: what start() hands a device's process, which can be in a core on trial; what a Worker holds


QUIET = 240    # seconds without a sign from a device's process before it counts as hanging; no step is that quiet


class Worker:
    """A device's process, from outside: what it has sent, and whether it still gets on."""

    alike = ()    # the tests it got stuck in one after the other for the same reason; and that reason (count_alike)
    alike_why = ''
    paused_itself = False    # paused by the run for that, not by a person
    so_far = None    # {test: what it came to until it was cut off or did not pass}, of those that can go on from there (driver/onward.py)
    got = None    # {test: how many of its steps were done when its process ended}
    anew = frozenset()    # tests that had not failed and are done once more all the same, as somebody said (--fixed TEST)
    pulse = None    # an emulator's, from its first start on (running/pulse.py)
    process = None    # until its first start; and still none, whatever starts says, when a run taken over from another core found it through

    def __init__(self, serial, name, jobs, options, shared):
        self.serial, self.name, self.jobs, self.options, self.shared = serial, name, jobs, options, shared
        self.due = set()    # tests with a fix, not done again yet
        self.next_up = []    # tests given a place in the line (--next, --place) that it didn't come to yet, and those before them, in this order: before all else, a redo too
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
        # a core on trial on this device (run.py --core -d; running/trial.py)
        self.core = ''    # its ID, from when it was asked for; '' when the device is in the run's own
        self.fallback = 0    # after trouble in so many tests it goes back by itself; 0: never
        self.ran = self.on = ''    # the core its process was started in; the core that began the test it was in last
        self.tried = {}    # the tests it did on the trial core, {name: how the last end was}
        self.trouble = {}    # those that count as trouble of that core, {name: why}
        self.out_of_it = False    # it can't go on at all with that core
        self.falling = False    # the run was told already that it goes back
        self.left_behind = ''    # the core it was taken back from: what still comes from there doesn't count
        self.owed_after = {}    # what had to pass again of the tests that are done anew after a trial

    def start(self, jobs=None, install=False, jammed=False):
        """jammed: it hung before, and an emulator is started again first."""
        self.pipe, end = multiprocessing.Pipe(duplex=False)
        # the app's version is only known once it was installed, and the device was ready
        self.at = None
        again = {job.name for job in jobs or self.jobs}
        its = {t['name']: t.get('modules', {}) for t in self.result['tests'] if not t['passed'] and not t['stopped']}
        failed = [(replace(job, so_far=self.came_to().get(job.name)), its[job.name]) for job in self.jobs if job.name in its and job.name not in again]
        options = {**self.options, 'failed': failed, 'jammed': jammed, 'given_up': self.given_up, 'read': self.read, 'install': install or (self.options['install'] and not self.result['app'])}
        start = self.serial, jobs or self.jobs, options, self.starts > 0, dict(self.fixed)
        # the frame starts it: with the device part in the version the run uses now, or in the core it tries (frame.py)
        self.starts += 1
        self.quiet, self.sign, self.seen = 0, None, time.monotonic()
        self.ran, self.on = self.core or CORE, ''
        self.sign_to_stop().unlink(missing_ok=True)
        self.process = frame.start_device(self.name, self.core, start, self.shared, end, self.options['out'])
        end.close()    # ours: so that the pipe ends when the process does
        if self.serial.startswith('emulator-') and self.options.get('restart'):
            self.pulse = (self.pulse or Pulse(self.serial, lambda: not self.over and not self.paused).watch()).begin()

    def frozen(self): return bool(self.pulse and self.pulse.frozen)

    def sign_to_stop(self):
        """The file that stops this device alone where it is (parts/device.py, Halt)."""
        return Path(self.options['out'], self.name, 'stop')

    def came_to(self):
        if self.so_far is None: self.so_far = {}    # also in a run that began before there was this
        return self.so_far

    def keep(self, point):
        """What a test whose steps stand by themselves came to so far: with its end, or step by step until its process
        is gone. One that passed begins at its first step when it is done again."""
        event, name, had = point.get('event'), point.get('test'), self.came_to()
        if event == 'begins':
            before = had.pop(name, None) or {}
            if not point.get('marks'): return
            on = point.get('goes_on', [])
            checks = before.get('checks', [])
            had[name] = {'app': point.get('app', ''), 'marks': point['marks'], 'done': list(on), 'kept': before.get('kept', {}), 'not_kept': before.get('not_kept', []), 'took': before.get('took', {}),
                         'checks': [c for c in checks[:before.get('of_steps', len(checks))] if c['step'] in on and c['result'] == 'PASS' and c['check'] != onward.CRASHED]}
        elif event == 'ends':
            had.pop(name, None)
            if point['whole'].get('marks') and not point['whole']['passed']: had[name] = point['whole']
        elif name not in had: return
        elif event == 'step done': had[name].update(done=[*had[name]['done'], point['step']], kept=point['kept'], not_kept=point.get('not_kept', []), took={**had[name]['took'], **point['took']})
        elif event is None: had[name]['checks'].append({k: point[k] for k in ('step', 'check', 'result', 'why', 'picture')})

    def count_end(self, why):
        """Its process ended in the test it is in. Twice in the same one: that one is left alone, unless it goes on where
        it was and got further in between."""
        done = len(self.came_to().get(self.at, {}).get('done', []))
        self.got = self.got or {}
        further = done > self.got.get(self.at, done)
        self.got[self.at] = done
        self.ended_in[self.at] = 1 if further else self.ended_in.get(self.at, 0) + 1
        if self.ended_in[self.at] > 1: self.given_up[self.at] = why
        return self.at in self.given_up

    def hangs(self):
        """Whether it gave no sign for long. Time counts only while this looks: a PC that slept isn't a process that hung."""
        sign = Path(self.options['out'], self.name, 'alive')
        now, at = time.monotonic(), sign.stat().st_mtime if sign.exists() else None
        self.quiet = 0 if at != self.sign else self.quiet + min(5, now - self.seen)
        self.sign, self.seen = at, now
        return self.quiet > QUIET

    def left_to_do(self):
        """First the tests that somebody said come next (--next), then those that failed and have a fix now, then those it
        didn't come to, then those that passed, when the app is another one since. Nothing else is done again without a
        fix. (--next before a redo since 23 Dec: a cleanup meant for before it came after it, TCL, 20 Dec.)"""
        failed = {t['name'] for t in self.result['tests'] if not t['passed']}
        through = {t['name'] for t in self.result['tests']}
        double_back = [job for job in self.jobs if job.name in failed & self.due or job.name in through & self.anew]
        rest = [job for job in self.jobs if job.name not in through]
        once_more = [job for job in self.jobs if job.name in self.owed and job not in double_back]
        line, first = double_back + rest + once_more, []
        for name in self.next_up:
            job = next((job for job in line if job.name == name), None)
            if job: line.remove(job); first.append(job)
        return [replace(job, first=1, kept={}, so_far=self.came_to().get(job.name)) for job in first + line]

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
            if self.count_end(why): jammed = False
            jobs.sort(key=lambda job: job.name != self.at)
        else: self.hung += 1
        if self.hung > 1 or not jobs:
            self.over, self.result['why'] = True, f'{why}; see {Path(self.options["out"], self.name, "log.txt")}'
        else: self.start(jobs, jammed=jammed)
        return {'event': 'again', 'at': time.strftime('%H:%M:%S'), 'device': self.name, 'why': why, 'gave_up': self.over}

    def halted(self, why):
        """While the run waits to go on in a new core: a device that hangs, or whose process ended, isn't started again
        here. It leaves; the new core starts it with what it has left, the test it was in from its first step,
        or from where it was when its steps stand by themselves."""
        self.process.kill()
        self.process.join(10)
        turn, holder, _ = self.shared
        if holder.value == self.serial.encode(): holder.value = b''; turn.release()    # the others wait for it
        self.over = True
        return {'event': 'left', 'at': time.strftime('%H:%M:%S'), 'device': self.name, 'finished': False, 'why': f'{why}; it goes on in the new core'}

    def more(self, told, place):
        """Tests were added (see --add): after those it has, or at a place in the line (1: next); then one that waits
        already moves there too. The test it is in doesn't count, and a place past the end of the line is the end."""
        known, its = {job.name for job in self.jobs}, project.Project(self.options['project'])
        new = [Job(file=t['file'], values=t['values'], sideways=t['sideways']) for t in told if self.name in t.get('devices', [self.name])]
        new = [job for job in new if not inventory.allowed(self.serial, job.file, its)]
        if place:
            names = [job.name for job in new]
            others = [job for job in self.jobs if job.name not in names]
            line = [job.name for job in self.left_to_do() if job.name not in (*names, self.at)]
            if place - 1 > len(line): self.jobs = others + new; self.next_up = [name for name in self.next_up if name not in names]; return
            first = [*line[:place - 1], *names]
            self.jobs = new + others
            self.next_up = [*first, *(name for name in self.next_up if name not in first)]
        else: self.jobs = self.jobs + [job for job in new if job.name not in known]

    def with_new_app(self, fix):
        """--add with --install: the tests named are done with the new app, also when they are over already (or are being
        done just now, with the old one: so this is looked at again when the device has left for the new app)."""
        names = [Job(**{k: t[k] for k in ('file', 'values', 'sideways')}).name for t in fix.get('add', []) if self.name in t.get('devices', [self.name])]
        over = {t['name']: t['passed'] for t in self.result['tests'] if t['name'] in names and not t['stopped']}
        for name, passed in over.items():
            if passed: self.owed[name] = max(self.owed.get(name, 0), 1)
            else: self.due.add(name)
        if fix.get('next') and any(name not in self.next_up for name in over): self.more(fix['add'], fix['next'])

    def pull(self, names):
        """Tests were taken out (see --remove): those it didn't begin yet. What was done already stays, with its result."""
        stays = {t['name'] for t in self.result['tests']} | {self.at}
        self.jobs = [job for job in self.jobs if job.name not in names or job.name in stays]
        for name in names: self.owed.pop(name, None); self.due.discard(name)
        self.anew = self.anew - set(names)
        self.next_up = [name for name in self.next_up if name not in names]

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
        if name in self.owed_after: self.owed[name] = self.owed_after.pop(name); return
        left = left - 1 if left else self.recheck if before and not before['passed'] and not before['stopped'] else 0
        if left: self.owed[name] = left

    def count_alike(self, whole):
        """Keeps the tests this device got stuck in, one after the other, for the same reason: numbers in it, such as
        seconds and places on the screen, don't make it another one. A test that passed or failed ends the row: it got on."""
        if whole['stopped']: return
        checks = whole.get('checks', [])
        why = next((c['why'] for c in checks if c['result'] == 'STUCK'), '')
        if whole['passed'] or not why or any(c['result'] == 'FAIL' for c in checks) or remedies.not_the_device(why): self.alike, self.alike_why = (), ''; return
        same = re.sub(r'\d+', '#', why)[:200]
        self.alike = (*(self.alike if same == self.alike_why else ()), whole['name'])
        self.alike = tuple(dict.fromkeys(self.alike))    # done again and stuck again: still one test
        self.alike_why = same

    def goes_on(self):
        """Whether it is through with what it had, but there is more to do: a fix came, or something has to pass again."""
        return self.over and not self.rests() and self.hung <= 1 and bool(self.fixes or self.owed and self.result['finished'])

    def rests(self):
        """Whether it is paused and through with the test it was in, with more to do after --resume."""
        return self.paused and self.over and self.hung <= 1 and bool(self.left_to_do())

    def trying(self):
        """Whether what comes from it now was done in the core on trial: from its next start on, not from when it was asked for."""
        return bool(self.core) and self.on == self.core

    def try_core(self, core, fallback=0):
        """From its next test on it is in this core (its ID), which the others don't have."""
        self.core, self.fallback = core, fallback or 0
        if core: self.left_behind = ''
        self.tried, self.trouble, self.out_of_it, self.falling = {}, {}, False, False
        self.alike, self.alike_why = (), ''    # in another core it counts anew

    def leave_core(self):
        """Back to the core the others have. What it did in the other one is done again; the names of those tests."""
        again = [t['name'] for t in self.result['tests'] if t['name'] in self.tried]
        for name in again:
            if name in self.owed: self.owed_after[name] = self.owed.pop(name)
        self.result['tests'] = [t for t in self.result['tests'] if t['name'] not in self.tried]
        for name in [n for n in self.came_to() if n in self.tried or n == self.at and self.trying()]: del self.so_far[name]    # from its first step
        # what went wrong with that core says nothing of this one: it may start as often as at first
        self.hung, self.ended_in, self.given_up = 0, {}, {}
        self.result['why'], self.through = '', False
        self.left_behind = self.core
        self.try_core('')
        return again

    def run_is_in(self, core):
        """The whole run goes on in this core. A device that tried it is on trial no more, and what it did counts; one
        that tried another leaves that one."""
        if self.core and self.core != core: self.leave_core()
        else: self.try_core('')
        if self.left_behind == core: self.left_behind = ''

    def named(self, tests): return {job.name for job in self.jobs if job.name in tests or Path(job.file).stem in tests}

    def meant(self, fix):
        """Whether what was told is for this device: --fixed, --pause and --remove can name some."""
        return not fix.get('devices') or self.name in fix['devices']

    def away(self):
        """Whether it left the run in trouble. One that only left to read what it was told says no reason."""
        return self.over and bool(self.result['why'])

    def take_named(self, fix):
        """The tests --fixed named: those that failed here, and those done once more though they had not. Looked at again
        when the device has left for it: it may have ended one of them only then."""
        if self.meant(fix): self.due |= self.named(fix['tests'])
        over = {t['name']: t['passed'] for t in self.result['tests'] if not t['stopped']}
        for name in self.named((fix.get('anew') or {}).get(self.name, [])) & set(over):
            self.anew = self.anew | {name}
            if over[name]: self.owed[name] = max(self.owed.get(name, 0), 1)

    def counted(self):
        """Takes what --fixed said since it was started last: each test named is done again, as one more try."""
        fixes, installs = self.fixes, [fix for fix in self.fixes if fix['install']]
        fixed = {name for fix in fixes if self.meant(fix) for name in (*fix['tests'], *(fix.get('anew') or {}).get(self.name, []))}
        self.fixes = []
        for name in fixed:
            self.fixed[name] = self.fixed.get(name, 0) + 1
            for of in (self.ended_in, self.given_up): of.pop(name, None)    # another try
        if installs: self.new_app(all(fix['only_failed'] for fix in installs))    # with the test it was in as that came
        for fix in installs: self.with_new_app(fix)
        for fix in fixes: self.take_named(fix)    # with those of earlier fixes it didn't come to yet
        return installs

    def double_back(self):
        """A fix came (see --fixed): goes on in a new process, which reads the tests and the project afresh."""
        installs = self.counted()
        cut = {t['name'] for t in self.result['tests'] if t['stopped']}
        jobs = self.left_to_do() if not cut else self.with_cut(cut)
        if not jobs: self.result['finished'] = self.through; return    # the news was for others: it stays as it left
        if self.process: self.process.join(30)
        self.over = False
        self.result['why'] = ''
        self.start(jobs, bool(installs))

    def with_cut(self, cut):
        """What is left, with the tests it was stopped in for a new core: they are not over."""
        self.result['tests'] = [t for t in self.result['tests'] if t['name'] not in cut]
        return self.left_to_do()

    def take(self, point):
        """Keeps what is for the results; the point as others should see it."""
        for k in ('android', 'screen', 'app'): self.result[k] = point.get(k) or self.result[k]
        if point.get('event') == 'begins': self.at, self.on = point['test'], point.get('core') or ''
        if point.get('event') == 'ends': self.at = None
        # it ends the test it was in, or one more, before it hears that it goes back: that one is done again too
        if point.get('event') == 'ends' and self.left_behind and self.on == self.left_behind: self.came_to().pop(point['test'], None); return point
        self.keep(point)
        if point.get('event') == 'ends':    # a test done once more counts as it went then
            whole = point['whole']    # kept in points.jsonl too: a run that goes on in another core reads it back
            self.due.discard(whole['name'])
            self.anew = self.anew - {whole['name']}
            self.next_up = [name for name in self.next_up if name != whole['name']]
            if self.trying(): self.tried[whole['name']] = whole    # what that core brings says nothing of the device's state
            else: self.count_alike(whole)
            self.count(whole)
            self.result['tests'] = [t for t in self.result['tests'] if t['name'] != whole['name']] + [whole]
        if point.get('event') == 'left': self.over, self.through = True, point['finished']; self.result.update(finished=point['finished'] and not self.fixes, why=point['why'])
        return point
