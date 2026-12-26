# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A test whose steps stand by themselves goes on where it was cut off (driver/onward.py): the rule itself, what the run
keeps for it, and whole runs on pretend devices. python -m unittest discover selftest"""
import tempfile
import time
import unittest
from pathlib import Path

from driver import onward, project, valid
from driver.lists import Job
from running.worker import Worker
from selftest import test_pretend
from selftest.pretend import setup
from selftest.test_pretend import events, points, until

STEPS = [{'mark': 'sign in', 'every time': True}, {'mark': 'one'}, {'mark': 'two'}, {'mark': 'three'}]


def check(step, result='PASS', name=''): return {'step': step, 'check': name or f'mark {step}', 'result': result, 'why': '', 'picture': ''}


def had(done, checks, **more): return {'app': 'a 1', 'marks': onward.marks(STEPS), 'done': done, 'checks': checks, 'kept': {'x': 1}, 'took': {}, **more}


class Stays(unittest.TestCase):
    def test_what_passed_stays_and_what_is_for_every_time_is_done_again(self):
        found = onward.stays(had([1, 2, 3], [check(1), check(2), check(3)]), STEPS, 'a 1')
        self.assertEqual((found['done'], [c['step'] for c in found['checks']], found['kept']), ([2, 3], [2, 3], {'x': 1}))

    def test_a_step_that_did_not_pass_is_done_again_and_its_failure_never_counts_as_done(self):
        found = onward.stays(had([1, 2, 3, 4], [check(1), check(2, 'FAIL'), check(3), check(4)]), STEPS, 'a 1')
        self.assertEqual((found['done'], [c['result'] for c in found['checks']]), ([3, 4], ['PASS', 'PASS']))

    def test_another_app_begins_anew(self):
        self.assertIsNone(onward.stays(had([1, 2], [check(2)]), STEPS, 'a 2'))
        self.assertIsNone(onward.stays(had([1, 2], [check(2)], app=''), STEPS, ''))    # it could not be told which app it is

    def test_after_a_crash_it_begins_anew(self):
        crash = [check(2), check(3), check(3, 'FAIL', onward.CRASHED)]
        self.assertIsNone(onward.stays(had([1, 2, 3], crash, of_steps=2), STEPS, 'a 1'))
        self.assertIsNone(onward.stays(had([1, 2, 3], crash), STEPS, 'a 1'))    # told step by step: nothing says where its steps ended

    def test_that_it_did_not_crash_is_not_counted_twice(self):
        found = onward.stays(had([1, 2, 3], [check(2), check(3), check(3, name=onward.CRASHED)], of_steps=2), STEPS, 'a 1')
        self.assertEqual(len(found['checks']), 2)

    def test_a_step_that_was_changed_or_moved_since_is_done_again(self):
        now = [STEPS[0], STEPS[1], {'mark': 'new'}, STEPS[2], STEPS[3]]
        self.assertEqual(onward.stays(had([1, 2, 3, 4], [check(n) for n in (1, 2, 3, 4)]), now, 'a 1')['done'], [2])

    def test_nothing_to_go_on_from(self):
        for before in (None, {}, {'checks': []}, had([], []), had([1], [check(1)])): self.assertIsNone(onward.stays(before, STEPS, 'a 1'))


class InTheFile(unittest.TestCase):
    def wrong(self, text):
        folder = Path(tempfile.mkdtemp())
        (folder / 'project.yaml').write_text('name: x\napp: x\n', encoding='utf8')
        (folder / 't.yaml').write_text('name: t\n' + text, encoding='utf8')
        return '\n'.join(valid.mistakes(folder / 't.yaml', project.Project(folder)))

    def test_every_time_needs_a_test_whose_steps_stand_by_themselves(self):
        self.assertIn('means something only with', self.wrong('steps:\n  - wait: 1\n    every time: true\n'))
        self.assertEqual('', self.wrong('each step by itself: true\nsteps:\n  - wait: 1\n    every time: true\n'))

    def test_it_is_true_or_false(self):
        self.assertIn('is true or false', self.wrong('each step by itself: perhaps\nsteps:\n  - wait: 1\n'))


class TheRunKeeps(unittest.TestCase):
    def setUp(self):
        self.w = Worker('emulator-5554', 'phone', [Job(file='walk.yaml'), Job(file='b.yaml')], {'recheck': 0, 'out': '.', 'project': '.'}, shared=None)

    def begins(self, goes_on=()): self.w.take({'event': 'begins', 'test': 'walk', 'app': 'a 1', 'marks': onward.marks(STEPS), 'goes_on': list(goes_on)})

    def step(self, n):
        self.w.take({'test': 'walk', **check(n)})
        self.w.take({'event': 'step done', 'test': 'walk', 'step': n, 'kept': {}, 'took': {}})

    def test_step_by_step_for_when_its_process_is_gone(self):
        self.begins(); self.step(1); self.step(2)
        job = self.w.left_to_do()[0]
        self.assertEqual((job.name, onward.stays(job.so_far, STEPS, 'a 1')['done']), ('walk', [2]))

    def test_across_two_interruptions(self):
        self.begins(); self.step(1); self.step(2)
        self.begins([2]); self.step(1); self.step(3)
        found = onward.stays(self.w.left_to_do()[0].so_far, STEPS, 'a 1')
        self.assertEqual((found['done'], [c['step'] for c in found['checks']]), ([2, 3], [2, 3]))

    def test_one_that_passed_begins_at_its_first_step_when_it_is_done_again(self):
        self.begins(); self.step(1)
        self.w.take({'event': 'ends', 'test': 'walk', 'whole': {'name': 'walk', 'passed': True, 'stopped': False, 'marks': ['x'], 'checks': []}})
        self.assertEqual(self.w.came_to(), {})

    def test_given_up_only_when_it_got_no_further(self):
        self.begins(); self.step(1)
        self.assertFalse(self.w.count_end('hung'))
        self.begins(); self.step(2)
        self.w.got = {'walk': 1}; self.w.came_to()['walk']['done'] = [1, 2]
        self.assertFalse(self.w.count_end('hung'))    # further than the last time
        self.assertTrue(self.w.count_end('hung'))

    def test_a_test_that_can_not_go_on_keeps_nothing(self):
        self.w.take({'event': 'begins', 'test': 'b', 'app': 'a 1'})
        self.w.take({'test': 'b', **check(1)})
        self.assertEqual(self.w.came_to(), {})


@unittest.skipIf(test_pretend.QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    def setUp(self): self.root = setup.copy()
    def run_py(self, *args, **kw): return setup.run_py(self.root, *args, **kw)
    def marks(self, device): return (self.root / 'out' / device / 'marks').read_text(encoding='utf8').split('\n')[:-1]

    def new_driver(self):
        with open(self.root / 'driver' / 'kit.py', 'a', encoding='utf8') as kit: kit.write('\n# a change, for a new core\n')

    def in_the_middle(self, device='fast'):
        until(self.root, lambda told: any(p['device'] == device and p['step'] == 3 for p in events(told, 'step done')))
        time.sleep(.5)

    def ended_well(self, device, marks, checks):
        told = points(self.root)
        self.assertEqual(told[-1]['result'], 'PASSED', (self.root / 'out' / device / 'log.txt').read_text(encoding='utf8')[-1500:])
        self.assertEqual(self.marks(device), marks)
        last = [p for p in events(told, 'ends') if p['device'] == device and p['test'].startswith('walk')][-1]['whole']
        self.assertEqual([c['step'] for c in last['checks'] if c['check'].startswith('mark')], checks)    # each once, those of before too
        self.assertEqual([c['check'] for c in last['checks']].count(onward.CRASHED), 1)
        return told

    def test_a_core_swap_in_the_middle_goes_on_where_it_was(self):
        run = self.run_py('walk', '-d', 'fast', wait=False)
        self.in_the_middle()
        self.new_driver()
        code, said = self.run_py('--core', 'now')
        self.assertEqual(code, 0, said)
        run.wait(180)
        self.ended_well('fast', ['sign in', 'one', 'two', 'put back', 'sign in', 'three', 'four', 'put back'], [2, 3, 1, 8, 9, 9])

    def test_one_device_alone_is_stopped_for_a_new_core_and_goes_on(self):
        run = self.run_py('walk', 'short', '-d', 'fast', 'slow', wait=False)
        self.in_the_middle()
        self.in_the_middle('slow')
        self.new_driver()
        code, said = self.run_py('--core', 'now', '-d', 'fast')
        self.assertEqual(code, 0, said)
        self.assertIn('stops where it is', said)
        until(self.root, lambda told: any(p['device'] == 'fast' and p.get('goes_on') for p in events(told, 'begins')))
        code, said = self.run_py('--core')    # to all: what fast did on trial stays
        self.assertEqual(code, 0, said)
        run.wait(180)
        told = self.ended_well('fast', ['sign in', 'one', 'two', 'put back', 'sign in', 'three', 'four', 'put back'], [2, 3, 1, 8, 9, 9])
        self.assertEqual(self.marks('slow'), ['sign in', 'one', 'two', 'three', 'four', 'put back'])    # never stopped
        self.assertFalse(any(p['device'] == 'slow' for p in events(told, 'again')))

    def test_after_its_process_hung_and_after_a_fix_it_does_only_what_it_owes(self):
        run = self.run_py('walk-hang', 'slow', '-d', 'hang', wait=False)
        until(self.root, lambda told: events(told, 'again'))
        run.wait(180)
        # flaky failed before it hung: it was owed, and passed as the test went on
        told = self.ended_well('hang', ['sign in', 'one', 'two', 'sign in', 'three'], [2, 4, 1, 6])
        self.assertEqual(events(told, 'begins')[1]['goes_on'], [2, 4])


if __name__ == '__main__': unittest.main()
