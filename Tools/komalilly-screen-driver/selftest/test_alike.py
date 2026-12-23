# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""--pause-after-stuck: a device that gets stuck in several tests in a row for the same reason waits, and the others go
on (22 Dec: a phone signed in to another server was stuck at the same step in every test of a run).
python -m unittest discover selftest"""
import json
import time
import types
import unittest

from driver.lists import Job
from running.worker import Worker
from selftest.pretend import setup
from selftest.test_pretend import QUICK, done, events, points, until

LIKE = 'nothing here is called "Library", 12 s'


def end(name, *checks, stopped=False):
    return {'name': name, 'passed': all(r == 'PASS' for r, _ in checks) and not stopped, 'stopped': stopped, 'checks': [{'result': r, 'why': w} for r, w in checks]}


class Alike(unittest.TestCase):
    def setUp(self): self.w = Worker('s', 'phone', [Job(file=f'{n}.yaml') for n in 'abc'], {'recheck': 0, 'out': '.', 'project': '.'}, shared=None)

    def after(self, *ends):
        for e in ends: self.w.count_alike(e)
        return self.w.alike

    def test_the_same_reason_in_a_row_counts_whatever_the_numbers_in_it(self):
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('b', ('PASS', ''), ('STUCK', LIKE.replace('12', '7')))), ('a', 'b'))

    def test_another_reason_begins_anew(self):
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('b', ('STUCK', 'the keyboard covers it'))), ('b',))

    def test_a_test_that_passes_or_fails_ends_the_row_and_one_cut_off_does_not(self):
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('b', ('PASS', ''))), ())
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('b', ('FAIL', 'x'), ('STUCK', LIKE))), ())
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('b', stopped=True)), ('a',))

    def test_the_same_test_again_is_one(self):
        self.assertEqual(self.after(end('a', ('STUCK', LIKE)), end('a', ('STUCK', LIKE))), ('a',))

    def test_what_a_core_on_trial_brings_does_not_count_nor_what_came_before_it(self):
        def ends(name, core):
            for point in ({'event': 'begins', 'test': name, 'core': core}, {'event': 'ends', 'test': name, 'whole': end(name, ('STUCK', LIKE))}): self.w.take(point)
        ends('a', 'ours')
        self.assertEqual(self.w.alike, ('a',))
        self.w.try_core('new', 2)
        self.assertEqual(self.w.alike, ())
        ends('b', 'new'); ends('c', 'new')
        self.assertEqual((self.w.alike, set(self.w.tried)), ((), {'b', 'c'}))
        self.w.leave_core()
        ends('b', 'new')    # it was in one more as it was told to go back
        self.assertEqual(self.w.alike, ())
        ends('b', 'ours')
        self.assertEqual(self.w.alike, ('b',))

    def test_what_would_stop_any_device_never_counts(self):
        for why in ('KOMGA_HOST is not set: give it in the environment', 'no step is called "x"', 'modules/around.py, which is out of order'):
            self.assertEqual(self.after(end('a', ('STUCK', why))), (), why)


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    """On hang, every test named s... is stuck the same way until its state is put right; fast is never."""

    def setUp(self):
        self.root = setup.copy()
        tests = self.root / 'projects' / 'pretend' / 'tests'
        for n in range(1, 6): (tests / f's{n}.yaml').write_text(f'name: s{n}\nsteps:\n  - slow: 2\n  - wrong state\n', encoding='utf8')
        (tests / 's2.yaml').write_text('name: s2\nflags: {pause_after_stuck: 0}\nsteps:\n  - slow: 2\n  - wrong state\n', encoding='utf8')
        self.names = [f's{n}' for n in range(1, 6)]

    def ended(self, told, device): return [p['test'] for p in events(told, 'ends') if p['device'] == device]

    def over(self, run):
        code = run.wait(100)
        return code, points(self.root), (self.root / 'run.txt').read_text(encoding='utf8')

    def test_it_waits_the_others_go_on_and_once_put_right_all_is_done(self):
        names = ['s1', 's3', 's4', 's5']
        run = setup.run_py(self.root, *names, '-d', 'fast', 'hang', wait=False)
        self.addCleanup(run.kill)
        told = until(self.root, lambda told: events(told, 'rests'))
        self.assertEqual(self.ended(told, 'fast'), names)
        self.assertLess(len(self.ended(told, 'hang')), 4, 'it did not go through them all')
        self.assertEqual(events(told, 'paused')[0]['devices'], ['hang'])
        item = [x['what'] for x in json.loads((self.root / 'out' / 'todo.json').read_text(encoding='utf8')) if 'hang waits' in x['what']]
        self.assertEqual(len(item), 1)
        self.assertIn('hang waits: stuck the same way in s1 and s3, so its state looks wrong', item[0])
        (self.root / 'out' / 'hang' / 'right').touch()
        for args in (('--fixed',), ('--resume', '-d', 'hang')): self.assertEqual(setup.run_py(self.root, *args)[0], 0)
        code, told, said = self.over(run)
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual({t for t in self.ended(told, 'hang')}, set(names))
        self.assertEqual(len(events(told, 'paused')), 2, 'once stopped, once let go')

    def test_0_never_and_a_test_can_say_so_for_itself(self):
        code, said = setup.run_py(self.root, 's1', 's3', 's4', '-d', 'hang', '--pause-after-stuck', '0')
        self.assertEqual((code, events(points(self.root), 'paused')), (2, []), said)
        code, said = setup.run_py(self.root, 's1', 's2', '-d', 'hang')    # s2: 0
        self.assertEqual((code, events(points(self.root), 'paused')), (2, []), said)

    def test_with_nobody_there_the_run_ends_without_the_rest(self):
        run = setup.run_py(self.root, *self.names, '-d', 'fast', 'hang', '--autopilot', '--pause-after-stuck', '3', wait=False)
        self.addCleanup(run.kill)
        code, told, said = self.over(run)
        self.assertEqual((code, done(said)[0]), (2, 'STUCK'), said)
        self.assertEqual(len(self.ended(told, 'fast')), 5)
        self.assertEqual(len(events(told, 'paused')), 1)

    def test_a_number_below_0_or_a_word_is_refused(self):
        for value in ('-1', 'x'):
            code, said = setup.run_py(self.root, 's1', '-d', 'fast', f'--pause-after-stuck={value}')
            self.assertNotEqual(code, 0)
            self.assertIn(f'{value} is not a number, 0 or more', said)


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class EndedFromOutside(unittest.TestCase):
    def test_nobody_is_shown_python_s_own_code(self):
        # while the devices' processes start: at which moment differs, so at several, side by side
        runs = []
        for after in (1.6, 2.2, 2.8):
            root = setup.copy()
            runs.append((root, time.monotonic() + after, setup.run_py(root, 'slow', '-d', 'fast', 'hang', 'slow', wait=False)))
        for root, at, run in runs:
            time.sleep(max(0, at - time.monotonic()))
            run.kill()
        time.sleep(6)
        for root, _, run in runs: self.assertNotIn('Traceback', (root / 'run.txt').read_text(encoding='utf8', errors='replace'))

    def test_a_process_not_up_yet_is_ended_and_none_is_started_after(self):
        import frame
        up, young = types.SimpleNamespace(is_set=lambda: True), types.SimpleNamespace(is_set=lambda: False)
        ended = []
        process = lambda name: types.SimpleNamespace(kill=lambda: ended.append(name))
        was = frame._starting[:]
        try:
            frame._starting[:] = [(process('up'), up), (process('young'), young)]
            frame.drop_starting()
            self.assertEqual(ended, ['young'])
            self.assertIsNone(frame.start_device('x', '', (), None, None, '.').pid)
        finally: frame._starting[:], frame._over = was, False


if __name__ == '__main__': unittest.main()
