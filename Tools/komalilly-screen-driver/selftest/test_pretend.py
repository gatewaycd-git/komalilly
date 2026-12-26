# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Whole runs on pretend devices (selftest/pretend): what a run does from start to end, and what a command does to a
run that is going on. These take a minute or two; each in a fresh copy of the driver (selftest/pretend/setup.py), so
nothing here can reach a real device. python -m unittest discover selftest"""
import json
import os
import re
import time
import unittest
from pathlib import Path

from selftest.pretend import setup

DONE = re.compile(r'^DONE (PASSED|FAILED|STUCK) checks=(\d+) failed=(\d+) stuck=(\d+)(?: not-connected=\S+)? results=', re.M)


def points(root):
    path = Path(root, 'out', 'points.jsonl')
    if not path.exists(): return []
    lines = path.read_text(encoding='utf8').splitlines()
    told = []
    for line in lines:
        try: told.append(json.loads(line))
        except ValueError: pass    # half written yet
    return told


def until(root, test, secs=120):
    """Waits until test(points) holds; the points then."""
    end = time.time() + secs
    while time.time() < end:
        told = points(root)
        if test(told): return told
        time.sleep(.5)
    raise AssertionError(f'not within {secs} s; the run told: {[" ".join(filter(None, (p.get("at"), p.get("device"), p.get("event") or p.get("result"), p.get("test")))) for p in points(root)]}')


def done(said):
    found = DONE.search(said)
    assert found, f'no DONE line in: {said[-800:]}'
    result, checks, failed, stuck = found.groups()
    return result, int(checks), int(failed), int(stuck)


def events(told, kind): return [p for p in told if p.get('event') == kind]


QUICK = os.environ.get('SELFTEST_QUICK') == '1'


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()

    def run_py(self, *args, **kw): return setup.run_py(self.root, *args, **kw)

    def test_a_run_tells_every_check_and_ends_with_the_same_last_line(self):
        code, said = self.run_py('flaky', 'slow', '-d', 'fast', 'slow')
        self.assertEqual((code, done(said)), (1, ('FAILED', 6, 2, 0)))
        results = json.loads(Path(self.root, 'out', 'results.json').read_text(encoding='utf8'))
        self.assertEqual(sorted(d['device'] for d in results['devices']), ['fast', 'slow'])
        told = points(self.root)
        self.assertEqual(told[0]['event'], 'started')
        self.assertEqual(told[-1], {**told[-1], 'event': 'done', 'result': 'FAILED'})
        self.assertEqual(len(events(told, 'ends')), 4)

    def test_why_then_again_does_only_what_failed(self):
        self.run_py('flaky', 'slow', '-d', 'fast')
        code, said = self.run_py('--why', 'flaky')
        self.assertIn('the first time', said)
        code, said = self.run_py('--again')
        self.assertEqual((code, done(said)), (0, ('PASSED', 2, 0, 0)))    # flaky only (its check, and that it didn't crash)
        self.assertEqual([p['test'] for p in events(points(self.root), 'begins')], ['flaky'])

    def test_fixed_while_the_run_goes_on_redoes_the_test_there(self):
        run = self.run_py('flaky', 'slow', '-d', 'fast', wait=False)
        until(self.root, lambda told: any(p.get('result') == 'FAIL' for p in told))
        code, said = self.run_py('--fixed', 'flaky')
        self.assertEqual(code, 0, said)
        run.wait(120)
        told = points(self.root)
        self.assertEqual(told[-1]['result'], 'PASSED')
        self.assertEqual(events(told, 'fixed')[0]['tests'], ['flaky'])
        # after the test it is in: that is flaky, unless this PC was so busy that slow had begun when the fix came
        first = next(i for i, p in enumerate(told) if p.get('event') == 'fixed')
        was_in = [p['test'] for p in events(told[:first], 'begins')][-1]
        self.assertEqual([p['test'] for p in events(told, 'ends')], ['flaky', 'flaky', 'slow'] if was_in == 'flaky' else ['flaky', 'slow', 'flaky'])

    def test_add_with_next_while_the_run_goes_on(self):
        run = self.run_py('slow', 'slow', '-d', 'fast', '-s', 'X=1', wait=False)
        until(self.root, lambda told: events(told, 'begins'))
        code, said = self.run_py('--add', 'flaky', '--next', '-d', 'fast')
        self.assertIn('comes next: flaky', said)
        run.wait(120)
        self.assertEqual([p['test'] for p in events(points(self.root), 'begins')][:2], ['slow', 'flaky'])

    def test_add_at_a_place_while_the_run_goes_on(self):
        run = self.run_py('slow', 'short', 'walk', '-d', 'fast', '-s', 'X=1', wait=False)
        until(self.root, lambda told: events(told, 'begins'))
        code, said = self.run_py('--add', 'flaky', '--place', '2', '-d', 'fast')
        self.assertIn('at place 2 in the line: flaky', said)
        run.wait(120)
        self.assertEqual([p['test'] for p in events(points(self.root), 'begins')][:4], ['slow', 'short', 'flaky', 'walk'])

    def test_another_app_in_the_middle_of_a_run(self):
        run = self.run_py('short', 'slow', 'walk', '-d', 'fast', '-s', 'X=1', wait=False)
        until(self.root, lambda told: [p for p in events(told, 'begins') if p['test'] == 'slow'])
        self.assertFalse(Path(self.root, 'installed').exists())
        code, said = self.run_py('--add', 'short', '--next', '--install', '--recheck-failed')
        self.assertIn('each device gets the new app after the test it is in', said)
        self.assertIn('comes next: short', said)
        run.wait(120)
        told = points(self.root)
        self.assertEqual([p['test'] for p in events(told, 'begins')], ['short', 'slow', 'short', 'walk'])    # slow wasn't cut off
        self.assertEqual(len(Path(self.root, 'installed').read_text(encoding='utf8').split()), 1, 'put on once')
        self.assertEqual(told[-1]['result'], 'PASSED')

    def test_a_device_that_hangs_is_started_again_and_goes_on(self):
        code, said = self.run_py('hang', '-d', 'hang', 'fast')
        told = points(self.root)
        again = events(told, 'again')
        self.assertEqual([(p['device'], p['gave_up']) for p in again], [('hang', False)])
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'))

    def test_a_step_that_never_ends_is_stuck_not_failed(self):
        code, said = self.run_py('endless', '-d', 'fast')
        self.assertEqual((code, done(said)), (2, ('STUCK', 2, 0, 1)))    # STUCK, exit 2: says nothing of the app
        stuck = [p for p in points(self.root) if p.get('result') == 'STUCK']
        self.assertIn('this step took too long', stuck[0]['why'])

    def test_a_device_asked_for_and_not_there_is_named_in_the_last_line(self):
        # all: every device written down; gone isn't connected, which doesn't stop the others
        code, said = self.run_py('hang', '-d', 'all', '-x', 'slow', 'hang')
        self.assertIn('not connected, so not tested: gone', said)
        self.assertRegex(said, r'DONE PASSED .* not-connected=gone results=')

    def test_fast_stops_every_device_at_the_first_failure(self):
        code, said = self.run_py('flaky', 'slow', '-d', 'fast', 'slow', '--fast')
        self.assertEqual(code, 1)
        self.assertNotIn('slow', [p['test'] for p in events(points(self.root), 'begins')])

    def test_check_finds_a_step_nobody_knows_without_a_device(self):
        code, said = self.run_py('broken', '--check')
        self.assertNotEqual(code, 0)
        self.assertIn('no such step', said)
        self.assertEqual(points(self.root), [])
        code, said = self.run_py('flaky', 'slow', '--check')
        self.assertEqual(code, 0, said)

    def test_core_swap_in_the_middle_of_a_run(self):
        run = self.run_py('slow', 'flaky', '-d', 'fast', 'slow', wait=False)
        until(self.root, lambda told: events(told, 'begins'))
        with open(self.root / 'driver' / 'kit.py', 'a', encoding='utf8') as kit: kit.write('\n# a change, for a new core\n')
        code, said = self.run_py('--core')
        self.assertEqual(code, 0, said)
        run.wait(180)
        told = points(self.root)
        self.assertTrue(events(told, 'carried on'), [p.get('event') for p in told])
        self.assertEqual([(p['from'], p['to']) for p in events(told, 'core')], [(told[0]['core'], events(told, 'carried on')[0]['core'])])
        self.assertEqual(told[-1]['event'], 'done')
        self.assertEqual(len({p['core'] for p in events(told, 'carried on')} | {told[0]['core']}), 2)

    def test_a_new_core_that_fails_to_take_over_goes_back_to_the_old_one(self):
        run = self.run_py('slow', 'flaky', '-d', 'slow', wait=False)    # slow: still going on once the new core was tried
        until(self.root, lambda told: events(told, 'begins'))
        # loads and passes its check, but ends as soon as it is to carry the run on
        script = self.root / 'running' / 'handover.py'
        text = script.read_text(encoding='utf8')
        self.assertEqual(text.count('def carry_on(a):\n'), 1, 'carry_on is not where this test breaks it')
        script.write_text(text.replace('def carry_on(a):\n', 'def carry_on(a):\n    raise SystemExit(9)\n'), encoding='utf8')
        with open(self.root / 'driver' / 'kit.py', 'a', encoding='utf8') as kit: kit.write('\n# a change, for a new core\n')
        code, said = self.run_py('--core')
        self.assertEqual(code, 0, said)
        run.wait(180)
        told = points(self.root)
        self.assertTrue(events(told, 'core failed'), [p.get('event') for p in told])
        back = events(told, 'carried on')
        self.assertTrue(back and back[-1]['back'] and back[-1]['core'] == told[0]['core'])
        self.assertEqual(told[-1]['event'], 'done')

    def test_a_test_for_one_device_at_a_time_never_runs_on_two_at_once(self):
        code, said = self.run_py('hang', '-d', 'fast', 'slow')
        self.assertEqual(code, 0, said)
        inside = 0
        for p in points(self.root):
            if p.get('event') == 'begins': inside += 1
            if p.get('event') == 'ends': inside -= 1
            self.assertLessEqual(inside, 1)

    def test_a_build_that_fails_runs_and_tells_nothing(self):
        code, said = self.run_py('slow', '-d', 'fast', '--build', more={'SCREEN_DRIVER_BUILD': 'echo error: it broke && exit 3'})
        self.assertNotEqual(code, 0)
        self.assertIn('the app was not built, so nothing was run or told', said)
        self.assertIn('error: it broke', said)
        self.assertEqual(points(self.root), [])
        self.assertFalse((self.root / 'installed').exists())

    def test_verbose_prints_every_check(self):
        code, said = self.run_py('slow', '-d', 'fast', '-v')
        self.assertRegex(said, r'PASS \[fast')

    def test_reports_of_the_run_for_people_and_programs_with_no_serial_numbers(self):
        code, said = self.run_py('flaky', '-d', 'fast', '--report-json', '--report-html')
        made = sorted(Path(self.root, 'out', 'reports').iterdir())
        self.assertEqual([p.suffix for p in made], ['.html', '.json'])
        report = json.loads(made[1].read_text(encoding='utf8'))
        self.assertEqual((report['result'], report['tests']['failed'], report['app']), ('FAILED', 1, 'Pretend'))
        self.assertNotIn('"serial"', made[1].read_text(encoding='utf8'))
        self.assertIn('flaky', made[0].read_text(encoding='utf8'))

    def test_a_test_that_failed_on_two_devices_goes_last_for_the_others(self):
        # slow takes six times as long over its first test: by then flaky failed on fast and hang, with no fix
        code, said = self.run_py('slow', 'flaky', 'short', '-d', 'fast', 'hang', 'slow')
        order = [p['test'] for p in events(points(self.root), 'begins') if p['device'] == 'slow']
        self.assertEqual(order, ['slow', 'short', 'flaky'])
        self.assertEqual(json.loads(Path(self.root, 'out', 'later.json').read_text(encoding='utf8')), ['flaky'])


if __name__ == '__main__': unittest.main()
