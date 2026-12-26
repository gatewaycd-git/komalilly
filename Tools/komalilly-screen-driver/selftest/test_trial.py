# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The staged core swap (FRAME-PLAN.md section 7 and step 6): a core on trial on some devices, what counts as its
trouble, falling back by itself, the way back by hand, one swap at a time and its lock; the frame outside the core.
python -m unittest discover selftest"""
import json
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

import frame
from driver import core, disk
from driver.lists import Job
from running import trial
from running.worker import Worker
from selftest.pretend import setup
from selftest.test_pretend import QUICK, done, events, points, until


def end(name='a', passed=False, stopped=False, checks=(), **more):
    return {'name': name, 'passed': passed, 'stopped': stopped, 'checks': [{'result': r, 'why': w} for r, w in checks], **more}


class Trouble(unittest.TestCase):
    def test_a_check_that_fails_never_counts(self):
        self.assertEqual(trial.trouble(end(checks=[('FAIL', 'x')]), True), '')
        self.assertEqual(trial.trouble(end(checks=[('FAIL', 'x'), ('STUCK', 'y')]), True), '')

    def test_an_error_in_the_driver_counts_whatever_the_others_did(self):
        self.assertIn('an error in the driver itself: KeyError', trial.trouble(end(checks=[('STUCK', 'x')], driver_error="KeyError: 'x'"), False))

    def test_stuck_counts_only_where_the_others_pass(self):
        stuck = end(checks=[('PASS', ''), ('STUCK', 'no such button')])
        self.assertEqual(trial.trouble(stuck, False), '')
        self.assertIn('no such button', trial.trouble(stuck, True))

    def test_what_passed_or_was_cut_off_is_none(self):
        self.assertEqual((trial.trouble(end(passed=True), True), trial.trouble(end(stopped=True), True)), ('', ''))

    def test_whose_error_it_is(self):
        from driver.home import HOME
        from parts.tests import in_the_driver

        def raised(code, file):
            try: exec(compile(code, str(file), 'exec'), {})
            except Exception as e: return e
        self.assertTrue(in_the_driver(raised('{}["x"]', HOME / 'driver' / 'droid.py')))
        self.assertTrue(in_the_driver(raised('import json; json.loads("{")', HOME / 'parts' / 'tests.py')), 'by way of Python itself')
        self.assertFalse(in_the_driver(raised('{}["x"]', HOME / 'modules' / 'around.py')))
        self.assertFalse(in_the_driver(raised('{}["x"]', HOME / 'projects' / 'p' / 'app.py')))


class Device(unittest.TestCase):
    """The worker of a device that tries a core."""

    def setUp(self):
        self.w = Worker('serial', 'phone', [Job(file=f'{n}.yaml') for n in 'abc'], {'recheck': 0, 'out': '.', 'project': '.'}, shared=None)

    def does(self, name, core, passed=True):
        self.w.take({'event': 'begins', 'test': name, 'core': core})
        self.w.take({'event': 'ends', 'test': name, 'whole': end(name, passed)})

    def left(self): return [job.name for job in self.w.left_to_do()]

    def test_what_it_did_on_trial_is_done_again_after_it_and_the_rest_is_not(self):
        self.does('a', 'old')
        self.w.try_core('new', 2)
        self.does('b', 'old')    # it was in this one when the trial was asked for
        self.does('c', 'new')
        self.assertEqual((list(self.w.tried), self.left()), (['c'], []))
        self.w.hung, self.w.over, self.w.given_up = 2, True, {'c': 'hung'}
        self.assertEqual(self.w.leave_core(), ['c'])
        self.assertEqual((self.left(), self.w.core, self.w.hung, self.w.given_up), (['c'], '', 0, {}))

    def test_what_still_comes_from_the_core_it_left_does_not_count(self):
        self.w.try_core('new')
        self.does('a', 'new')
        self.w.take({'event': 'begins', 'test': 'b', 'core': 'new'})
        self.w.leave_core()
        self.w.take({'event': 'ends', 'test': 'b', 'whole': end('b', True)})
        self.does('c', 'new')    # begun before it heard
        self.assertEqual(self.left(), ['a', 'b', 'c'])
        self.does('a', 'old')
        self.assertEqual(self.left(), ['b', 'c'])

    def test_what_had_to_pass_again_still_has_to(self):
        self.w.owed = {'c': 2}
        self.w.try_core('new')
        self.does('c', 'new')    # one of the two, on trial
        self.w.leave_core()
        self.does('c', 'old')
        self.assertEqual(self.w.owed, {'c': 1})

    def test_a_run_that_goes_on_in_the_core_on_trial_keeps_what_was_done_in_it(self):
        self.w.try_core('new')
        self.does('a', 'new')
        self.w.run_is_in('new')
        self.assertEqual((self.left(), self.w.core), (['b', 'c'], ''))

    def test_a_run_that_goes_back_to_another_core_does_it_again(self):
        self.w.try_core('new')
        self.does('a', 'new')
        self.w.run_is_in('old')
        self.assertEqual((self.left(), self.w.core), (['a', 'b', 'c'], ''))


class Lock(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='swap-'))
        self.points = [{'event': 'started', 'run': '2026-12-22', 'at': '10:00:00'}]
        self.swap = {'core': 'new', 'from': 'old', 'kind': 'trial', 'devices': ['phone']}

    def test_a_second_one_is_told_which_is_in_flight_and_after_it_settled_it_can_come(self):
        self.assertEqual(frame.begin_swap(self.out, self.points, self.swap), ('', ''))
        there, _ = frame.begin_swap(self.out, self.points, {**self.swap, 'core': 'third'})
        self.assertEqual((there['core'], frame.swap_now(self.out, self.points)['core']), ('new', 'new'))
        frame.end_swap(self.out)
        self.assertIsNone(frame.swap_now(self.out, self.points))
        self.assertEqual(frame.begin_swap(self.out, self.points, {**self.swap, 'core': 'third'}), ('', ''))

    def test_the_way_back_takes_its_place(self):
        frame.begin_swap(self.out, self.points, self.swap)
        self.assertEqual(frame.begin_swap(self.out, self.points, {**self.swap, 'core': 'old'}, instead_of=self.swap), ('', ''))
        self.assertEqual(frame.swap_now(self.out, self.points)['core'], 'old')

    def test_one_of_a_run_that_is_gone_is_taken_over_and_said(self):
        frame.begin_swap(self.out, self.points, self.swap)
        later = [{**self.points[0], 'at': '11:00:00'}]
        self.assertIsNone(frame.swap_now(self.out, later))
        there, said = frame.begin_swap(self.out, later, {**self.swap, 'core': 'third'})
        self.assertEqual(there, '')
        self.assertIn('left behind by a run that is gone', said)

    def test_one_the_run_never_heard_of_counts_only_for_a_while(self):
        frame.begin_swap(self.out, self.points, self.swap)
        path = self.out / frame.SWAP
        disk.write_json(path, {**disk.read_json(path), 'time': time.time() - frame.UNTOLD - 1})
        self.assertIsNone(frame.swap_now(self.out, self.points))
        self.assertIsNotNone(frame.swap_now(self.out, [*self.points, {'event': 'fixed', 'core': 'new'}]), 'the run has it: it counts')

    def test_a_damaged_one_is_none(self):
        frame.begin_swap(self.out, self.points, self.swap)
        (self.out / frame.SWAP).write_text('{"core": "ne', encoding='utf8')
        self.assertIsNone(frame.swap_now(self.out, self.points))

    def test_a_swap_that_can_not_be_told_leaves_the_trial_in_flight(self):
        import types
        from actions import swap
        frame.begin_swap(self.out, self.points, self.swap)
        with mock.patch.object(swap, 'tell_run', return_value=False), self.assertRaises(SystemExit):
            swap.tell(types.SimpleNamespace(out=self.out), self.points, {**self.swap, 'kind': 'all'}, {}, self.swap)
        self.assertEqual(frame.swap_now(self.out, self.points)['kind'], 'trial')


class OutsideTheCore(unittest.TestCase):
    def test_the_frame_is_in_no_snapshot(self):
        self.assertNotIn('frame.py', core.files())

    def test_a_core_that_asks_for_another_frame_is_refused(self):
        from selftest.test_core import copy_of_driver
        root = copy_of_driver()
        path = root / 'parts' / 'device.py'
        text = path.read_text(encoding='utf8')
        self.assertEqual(text.count("'frame': 2}"), 1)
        path.write_text(text.replace("'frame': 2}", "'frame': 3}"), encoding='utf8')
        with self.assertRaises(core.CoreError) as said: core.snapshot(Path(tempfile.mkdtemp(prefix='core-out-')), root)
        self.assertIn('it asks for another frame than the one it is to run with (frame 3 against 2)', str(said.exception))


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    """fast and hang are as quick as each other: hang tries the core, fast keeps the run's."""
    COUNT = 6

    def setUp(self):
        self.root = setup.copy()
        for n in range(1, self.COUNT + 1):
            (self.root / 'projects' / 'pretend' / 'tests' / f't{n}.yaml').write_text(f'name: t{n}\nsteps:\n  - slow: 3\n', encoding='utf8')
        self.names = [f't{n}' for n in range(1, self.COUNT + 1)]

    def start(self):
        self.run_now = setup.run_py(self.root, *self.names, '-d', 'fast', 'hang', wait=False)
        self.addCleanup(self.run_now.kill)
        self.old = until(self.root, lambda told: len(events(told, 'begins')) == 2)[0]['core']

    def change(self, file='driver/kit.py', was='', becomes='\n# another core\n'):
        path = self.root / file
        text = path.read_text(encoding='utf8')
        if was: self.assertEqual(text.count(was), 1, f'{file} is not as this test changes it')
        path.write_text(text.replace(was, becomes) if was else text + becomes, encoding='utf8')

    def core(self, *args, fine=True):
        code, said = setup.run_py(self.root, '--core', *args)
        self.assertEqual(code == 0, fine, said)
        return said

    def over(self):
        code = self.run_now.wait(180)
        told = points(self.root)
        return code, told, (self.root / 'run.txt').read_text(encoding='utf8')

    def cores(self, told, device): return [p['core'] for p in events(told, 'begins') if p['device'] == device]

    def results(self): return json.loads((self.root / 'out' / 'results.json').read_text(encoding='utf8'))

    def test_a_trial_reaches_only_the_device_named_and_then_goes_on_to_all(self):
        self.start()
        self.change()
        self.assertIn('is on trial on hang', self.core('--on', 'hang'))
        told = until(self.root, lambda told: len(set(self.cores(told, 'hang'))) == 2)
        new = self.cores(told, 'hang')[-1]
        self.assertEqual(set(self.cores(told, 'fast')), {self.old})
        self.assertIn(new, (self.root / 'out' / 'versions.yaml').read_text(encoding='utf8'))
        self.assertIn('one core swap at a time', self.core('-d', 'fast', fine=False))
        self.assertIn('the run goes on in the new core', self.core())
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual((self.cores(told, 'fast')[-1], self.cores(told, 'hang')[-1]), (new, new))
        self.assertEqual(len(events(told, 'ends')), 2 * self.COUNT, 'nothing was done twice')
        self.assertEqual([p['core'] for p in events(told, 'swap settled')], [new])
        self.assertFalse((self.root / 'out' / frame.SWAP).exists())

    def test_a_run_that_ends_with_a_device_on_trial_is_not_whole_and_counts_it_apart(self):
        self.start()
        self.change()
        self.core('-d', 'hang')
        code, told, said = self.over()
        self.assertEqual((code, self.results()['result'], list(self.results()['on_trial'])), (2, 'STUCK', ['hang']))
        self.assertEqual(self.results()['checks'], self.COUNT, "only fast's: that the app did not crash, once a test")
        self.assertRegex(said, r'DONE STUCK checks=\d+ failed=0 stuck=0 on-trial=hang results=')
        self.assertFalse((self.root / 'out' / frame.SWAP).exists())

    def test_it_falls_back_by_itself_after_trouble_in_so_many_tests_and_does_them_again(self):
        self.start()
        self.change('parts/tests.py', "        for self.at, line in enumerate(self.test['steps'], 1):\n", "        raise KeyError('a broken core')\n        for self.at, line in enumerate(self.test['steps'], 1):\n")
        self.assertIn('After trouble in 2 tests', self.core('-d', 'hang', '--fallback-after', '2'))
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual([(p['trouble'], p['of']) for p in events(told, 'trial')], [(0, 2), (1, 2), (2, 2)])
        self.assertIn('an error in the driver itself: KeyError', events(told, 'trial')[1]['why'])
        over = events(told, 'trial over')
        self.assertEqual([p['how'] for p in over], ['fell back'])
        self.assertGreaterEqual(len(over[0]['again']), 2)
        self.assertEqual((set(self.cores(told, 'fast')), self.cores(told, 'hang')[-1]), ({self.old}, self.old))
        self.assertEqual({t['name'] for d in self.results()['devices'] for t in d['tests'] if t['passed']}, set(self.names))
        self.assertEqual(len(events(told, 'swap settled')), 1)

    def test_without_the_flag_nothing_goes_back_by_itself_and_core_back_does_it(self):
        self.start()
        self.change('parts/device.py', "    serial, jobs, options, again, fixed = start\n", "    serial, jobs, options, again, fixed = start\n    os._exit(3)\n")    # passes its check, and ends as it is to work
        self.core('-d', 'hang')
        told = until(self.root, lambda told: any(p['gave_up'] for p in events(told, 'again')))
        self.assertEqual(events(told, 'trial over'), [])
        self.assertIn('is taken back', self.core('back'))
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual([p['how'] for p in events(told, 'trial over')], ['was taken back'])
        self.assertEqual(set(self.cores(told, 'hang')), {self.old})

    def test_one_that_can_not_go_on_at_all_falls_back_before_the_number_is_reached(self):
        self.start()
        self.change('parts/device.py', "    serial, jobs, options, again, fixed = start\n", "    serial, jobs, options, again, fixed = start\n    os._exit(3)\n")
        self.core('-d', 'hang', '--fallback-after', '5')
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertIn('it could not go on with it at all', events(told, 'trial over')[0]['why'])

    def test_a_core_that_is_fine_on_trial_and_can_not_take_the_run_over(self):
        self.start()
        self.change('running/handover.py', 'def carry_on(a):\n', 'def carry_on(a):\n    raise SystemExit(9)\n')
        self.change()    # carry_on is one of the run's own packages: with a new core, both are new
        self.core('-d', 'hang')
        told = until(self.root, lambda told: len([p for p in events(told, 'ends') if p['device'] == 'hang']) >= 3)
        self.core()
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertTrue(events(told, 'core failed'))
        self.assertEqual(self.cores(told, 'hang')[-1], self.old)
        whole = {d['device']: {t['name'] for t in d['tests'] if t['passed']} for d in self.results()['devices']}
        self.assertEqual(whole, {'fast': set(self.names), 'hang': set(self.names)})
        self.assertFalse((self.root / 'out' / frame.SWAP).exists())

    def test_a_whole_swap_can_be_taken_back_after_it_and_while_it_is_on_its_way(self):
        self.start()
        self.change()
        self.core()    # each device is in a test of three seconds: the way back comes while they end it, or just after
        self.core('back')
        until(self.root, lambda told: len(events(told, 'swap settled')) >= 1)
        self.core()
        until(self.root, lambda told: len(events(told, 'swap settled')) >= 2)
        self.assertIn(f'the run goes back to core {self.old}', self.core('back'))
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual({self.cores(told, d)[-1] for d in ('fast', 'hang')}, {self.old})

    def test_what_was_done_on_trial_stays_done_once_all_had_that_core_also_when_the_run_goes_back(self):
        # 22 Dec, on the emulators: after a trial, --core for all and --core back, the phone did a test again
        self.start()
        self.change()
        self.core('-d', 'hang')
        until(self.root, lambda told: len(set(self.cores(told, 'hang'))) == 2)
        self.core()
        until(self.root, lambda told: events(told, 'swap settled'))
        self.core('back')
        code, told, said = self.over()
        self.assertEqual((code, done(said)[0], len(events(told, 'carried on'))), (0, 'PASSED', 2), said)
        self.assertEqual([(p['device'], p['test']) for p in events(told, 'ends') if [(q['device'], q['test']) for q in events(told, 'ends')].count((p['device'], p['test'])) > 1], [])

    def test_what_is_refused_and_leaves_the_run_as_it_is(self):
        self.start()
        self.change()
        for args, words in ((('back',), 'there is no core to go back to'), (('back', '-d', 'hang'), 'give it without -d'), (('-d', 'tablet'), 'tablet is not in this run'),
                            (('--fallback-after', '2'), '--fallback-after goes with --core and -d'), (('-d', 'hang', '--fallback-after', '0'), '1 or more'),
                            (('nonsense',), 'not nonsense')):
            with self.subTest(args): self.assertIn(words, self.core(*args, fine=False))
        code, told, said = self.over()
        self.assertEqual((code, events(told, 'fixed'), len(events(told, 'ends'))), (0, [], 2 * self.COUNT))


if __name__ == '__main__': unittest.main()
