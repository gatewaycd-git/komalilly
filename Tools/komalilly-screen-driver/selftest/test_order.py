# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The order of a device's work, as the old driver has it (INVENTORY.md, section 4). These tests pin today's behaviour
so the frame can be compared with it. One is not as it was, on purpose: --next goes before a redo too (23 Dec). python -m unittest discover selftest"""
import os
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

from driver import inventory, project
from driver.lists import Job
from running.worker import QUIET, Worker


def worker(*names, recheck=0):
    """A device's Worker with these tests, its process never started."""
    w = Worker('emulator-5554', 'phone', [Job(file=f'{n}.yaml') for n in names],
               {'recheck': recheck, 'out': '.', 'project': '.'}, shared=None)
    w.start = mock.Mock()    # what it would start is what the tests look at
    return w


def ended(w, name, passed, stopped=False):
    """A test came to its end on the device, as the run takes it in."""
    whole = {'name': name, 'passed': passed, 'stopped': stopped}
    w.count(whole)
    w.result['tests'] = [t for t in w.result['tests'] if t['name'] != name] + [whole]


def names(jobs): return [job.name for job in jobs]


def fix(w, *tests, install=False, only_failed=False):
    """--fixed came for these tests."""
    w.fixes.append({'tests': list(tests), 'install': install, 'only_failed': only_failed})
    return w.counted()


class LeftToDo(unittest.TestCase):
    def test_a_fixed_failure_comes_first_then_what_is_not_done(self):
        w = worker('a', 'b', 'c', 'd')
        ended(w, 'a', True)
        ended(w, 'b', False)
        fix(w, 'b')
        self.assertEqual(names(w.left_to_do()), ['b', 'c', 'd'])

    def test_nothing_is_done_again_without_a_fix(self):
        w = worker('a', 'b', 'c')
        ended(w, 'a', True)
        ended(w, 'b', False)
        self.assertEqual(names(w.left_to_do()), ['c'])

    def test_a_redo_starts_at_its_first_step_with_nothing_kept(self):
        w = worker('a', 'b')
        w.jobs[0] = Job(file='a.yaml', first=4, kept={'x': 1})
        ended(w, 'a', False)
        fix(w, 'a')
        first = w.left_to_do()[0]
        self.assertEqual((first.name, first.first, first.kept), ('a', 1, {}))

    def test_what_passed_with_another_app_comes_last(self):
        w = worker('a', 'b', 'c')
        ended(w, 'a', True)
        ended(w, 'b', False)
        fix(w, 'b', install=True)
        self.assertEqual(names(w.left_to_do()), ['b', 'c', 'a'])

    def test_with_recheck_failed_only_what_had_failed_passes_again(self):
        w = worker('a', 'b', 'c')
        ended(w, 'a', True)
        ended(w, 'b', False)
        ended(w, 'b', True)    # passed meanwhile, but it had failed
        fix(w, 'c', install=True, only_failed=True)
        self.assertEqual(w.owed, {'b': 1})


class Rechecks(unittest.TestCase):
    def test_a_pass_after_a_failure_owes_as_many_more_as_recheck_says(self):
        w = worker('a', recheck=2)
        ended(w, 'a', False)
        ended(w, 'a', True)
        self.assertEqual(w.owed, {'a': 2})
        ended(w, 'a', True)
        self.assertEqual(w.owed, {'a': 1})
        ended(w, 'a', True)
        self.assertEqual(w.owed, {})

    def test_a_failure_is_remembered_whatever_comes_after(self):
        w = worker('a')
        ended(w, 'a', False)
        ended(w, 'a', True)
        self.assertIn('a', w.has_failed)

    def test_a_stopped_test_is_no_failure_of_the_app(self):
        w = worker('a', recheck=1)
        ended(w, 'a', False, stopped=True)
        ended(w, 'a', True)
        self.assertNotIn('a', w.has_failed)
        self.assertEqual(w.owed, {})

    def test_a_higher_recheck_later_adds_to_what_passed_and_is_listed(self):
        w = worker('a', 'b', recheck=1)
        ended(w, 'a', True)
        ended(w, 'b', True)
        w.from_now(3, listed={'a'})
        self.assertEqual((w.owed, w.recheck), ({'a': 2}, 3))


class AddAndRemove(unittest.TestCase):
    def setUp(self):
        # which tests a device may have is the project's business: here all of them
        for patch in (mock.patch.object(project, 'Project'), mock.patch.object(inventory, 'allowed', return_value='')):
            patch.start()
            self.addCleanup(patch.stop)

    def told(self, *tests): return [{'file': f'{t}.yaml', 'values': {}, 'sideways': False} for t in tests]

    def test_added_tests_come_after_those_it_has_and_never_twice(self):
        w = worker('a', 'b')
        w.more(self.told('b', 'c'), place=0)
        self.assertEqual(names(w.jobs), ['a', 'b', 'c'])

    def test_next_puts_them_first_and_moves_one_that_waits_up(self):
        w = worker('a', 'b', 'c')
        w.more(self.told('x', 'c'), place=1)
        self.assertEqual(names(w.jobs), ['x', 'c', 'a', 'b'])

    def test_a_next_test_goes_before_a_redo(self):
        # TCL, 20 Dec: the cleanup queued with --next came after the redo of folder-access, which failed again on what
        # the cleanup would have taken away. Whoever says next means next.
        w = worker('folder-access', 'b')
        ended(w, 'folder-access', False)
        w.more(self.told('cleanup'), place=1)
        fix(w, 'folder-access')
        self.assertEqual(names(w.left_to_do()), ['cleanup', 'folder-access', 'b'])
        w.take({'event': 'begins', 'test': 'cleanup'})
        w.take({'event': 'ends', 'whole': {'name': 'cleanup', 'passed': False, 'stopped': False}})
        self.assertEqual(names(w.left_to_do()), ['folder-access', 'b'])    # next once; done again only with a fix, as any other
        fix(w, 'cleanup')
        self.assertEqual(names(w.left_to_do()), ['cleanup', 'folder-access', 'b'], 'both redos, as they are in its list')

    def test_the_last_next_comes_first_and_one_taken_out_is_forgotten(self):
        w = worker('a', 'b')
        ended(w, 'a', False)
        w.more(self.told('x'), place=1)
        w.more(self.told('y'), place=1)
        fix(w, 'a')
        self.assertEqual(names(w.left_to_do()), ['y', 'x', 'a', 'b'])
        w.pull({'x'})
        w.more(self.told('x'), place=0)    # added once more, but not as the next one
        self.assertEqual(names(w.left_to_do()), ['y', 'a', 'b', 'x'])

    def test_a_place_further_on_in_the_line(self):
        w = worker('a', 'b', 'c')
        w.at = 'a'    # it is in this one: that is no place in the line
        line = lambda: [name for name in names(w.left_to_do()) if name != 'a']
        w.more(self.told('x'), place=2)
        self.assertEqual(line(), ['b', 'x', 'c'])
        w.more(self.told('y', 'z'), place=3)
        self.assertEqual(line(), ['b', 'x', 'y', 'z', 'c'])
        w.more(self.told('c'), place=1)    # one that waits already moves
        self.assertEqual(line(), ['c', 'b', 'x', 'y', 'z'])
        w.take({'event': 'ends', 'whole': {'name': 'a', 'passed': True, 'stopped': False}})
        w.take({'event': 'ends', 'whole': {'name': 'c', 'passed': True, 'stopped': False}})
        self.assertEqual(names(w.left_to_do()), ['b', 'x', 'y', 'z'])

    def test_a_place_past_the_end_of_the_line_is_the_end(self):
        w = worker('a', 'b')
        w.more(self.told('x'), place=9)
        w.more(self.told('a'), place=9)
        self.assertEqual(names(w.left_to_do()), ['b', 'x', 'a'])

    def test_a_place_after_a_redo(self):
        w = worker('a', 'b', 'c')
        ended(w, 'a', False)
        fix(w, 'a')
        w.more(self.told('x'), place=2)
        self.assertEqual(names(w.left_to_do()), ['a', 'x', 'b', 'c'])
        ended(w, 'a', True)
        self.assertEqual(names(w.left_to_do())[:1], ['x'])

    def swap(self, w, *tests, next=1, only_failed=True):
        """--add TESTS --next --install, as the run takes it in; the device then ends the test it is in and leaves."""
        fix = {'tests': [], 'install': True, 'only_failed': only_failed, 'add': self.told(*tests), 'next': next}
        w.fixes.append(fix)
        w.new_app(only_failed); w.more(fix['add'], next); w.with_new_app(fix)

    def test_with_another_app_tests_that_are_over_are_done_again_and_come_next(self):
        w = worker('a', 'b', 'c', 'd')
        ended(w, 'a', True)
        ended(w, 'b', False)
        self.swap(w, 'b', 'a', 'x')
        self.assertTrue(w.counted())    # what start() is told: the app is put on
        self.assertEqual(names(w.left_to_do()), ['b', 'a', 'x', 'c', 'd'])
        for name in ('b', 'a', 'x'): w.take({'event': 'ends', 'whole': {'name': name, 'passed': True, 'stopped': False}})
        self.assertEqual(names(w.left_to_do()), ['c', 'd'])

    def test_with_another_app_the_test_it_was_in_is_done_again_too(self):
        w = worker('a', 'b', 'c')
        w.take({'event': 'begins', 'test': 'a'})
        self.swap(w, 'a')
        w.take({'event': 'ends', 'whole': {'name': 'a', 'passed': True, 'stopped': False}})    # still with the old one
        w.counted()
        self.assertEqual(names(w.left_to_do()), ['a', 'b', 'c'])

    def test_with_another_app_the_rest_that_passed_comes_last_unless_only_failures_are_checked(self):
        for only_failed, last in ((False, ['c', 'a']), (True, ['c'])):
            w = worker('a', 'b', 'c')
            ended(w, 'a', True)
            ended(w, 'b', True)
            self.swap(w, 'b', only_failed=only_failed)
            w.counted()
            self.assertEqual(names(w.left_to_do()), ['b', *last])

    def test_a_device_never_gets_a_test_meant_for_others(self):
        w = worker('a')
        w.more([{**self.told('x')[0], 'devices': ['tablet']}], place=0)
        self.assertEqual(names(w.jobs), ['a'])

    def test_remove_takes_only_what_has_not_begun_and_its_rechecks(self):
        w = worker('a', 'b', 'c', 'd', recheck=1)
        ended(w, 'a', False)
        ended(w, 'a', True)    # owes one more
        w.at = 'b'
        fix(w, 'c')
        w.pull({'a', 'b', 'c', 'd'})
        self.assertEqual(names(w.jobs), ['a', 'b'])    # done or begun: they stay, with their results
        self.assertEqual((w.owed, w.due), ({}, set()))


class AgainAndRest(unittest.TestCase):
    def setUp(self):
        self.w = worker('a', 'b', 'c')
        self.w.process = mock.Mock()
        self.w.shared = (mock.Mock(), mock.Mock(value=b''), None)

    def test_a_process_that_ended_starts_again_with_its_test_first(self):
        self.w.at = 'b'
        ended(self.w, 'a', True)
        said = self.w.again('it gave no sign')
        self.assertFalse(said['gave_up'])
        self.assertEqual(names(self.w.start.call_args[0][0]), ['b', 'c'])

    def test_twice_in_the_same_test_that_test_is_given_up(self):
        self.w.at = 'b'
        self.w.again('it gave no sign')
        self.w.at = 'b'
        self.w.again('it gave no sign')
        self.assertIn('b', self.w.given_up)
        self.assertFalse(self.w.over)

    def test_twice_outside_a_test_the_device_ends(self):
        self.w.again('it gave no sign')
        said = self.w.again('it gave no sign')
        self.assertTrue(said['gave_up'] and self.w.over)

    def test_its_turn_at_a_one_device_test_is_freed(self):
        turn, holder, _ = self.w.shared
        holder.value = self.w.serial.encode()
        self.w.again('it gave no sign')
        turn.release.assert_called_once()

    def test_a_fix_gives_a_test_that_was_given_up_another_try(self):
        self.w.given_up['b'] = 'it hung'
        self.w.ended_in['b'] = 2
        fix(self.w, 'b')
        self.assertNotIn('b', self.w.given_up)
        self.assertNotIn('b', self.w.ended_in)

    def test_paused_it_rests_with_more_to_do_and_doesnt_go_on(self):
        ended(self.w, 'a', True)
        self.w.paused, self.w.over = True, True
        self.assertTrue(self.w.rests())
        fix(self.w, 'a')
        self.assertFalse(self.w.goes_on())



class Signs(unittest.TestCase):
    """Whether a device's process hangs: only the time the run itself looks counts."""

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='signs-'))
        (self.out / 'phone').mkdir()
        (self.out / 'phone' / 'alive').write_text('', encoding='utf8')
        self.w = Worker('emulator-5554', 'phone', [], {'recheck': 0, 'out': str(self.out), 'project': '.'}, shared=None)
        self.w.quiet, self.w.sign, self.w.seen = 0, None, 0

    def looks(self, *at):
        """The run looks at these moments; the device gives no new sign meanwhile."""
        with mock.patch.object(time, 'monotonic', side_effect=at):
            return [self.w.hangs() for _ in at]

    def test_silent_for_longer_than_quiet_hangs(self):
        self.assertEqual(self.looks(*range(0, QUIET + 20, 2))[-1], True)

    def test_a_pc_that_slept_is_not_a_hang(self):
        # two looks an hour apart: the hour counts as five seconds at most
        self.assertEqual(self.looks(0, 2, 3600, 3602), [False, False, False, False])
        self.assertLess(self.w.quiet, 10)

    def test_a_new_sign_starts_the_count_anew(self):
        self.looks(*range(0, 100, 2))
        os.utime(self.out / 'phone' / 'alive', (1, 1))
        self.looks(100)
        self.assertEqual(self.w.quiet, 0)


class HandOver(unittest.TestCase):
    def test_a_device_that_hangs_during_a_core_swap_leaves_for_the_new_core(self):
        w = worker('a', 'b')
        w.process = mock.Mock()
        turn, holder = mock.Mock(), mock.Mock(value=b'emulator-5554')
        w.shared = (turn, holder, None)
        said = w.halted('it gave no sign')
        self.assertEqual((said['event'], said['finished']), ('left', False))
        self.assertIn('it goes on in the new core', said['why'])
        self.assertTrue(w.over)
        w.start.assert_not_called()
        turn.release.assert_called_once()

    def test_a_fix_for_a_device_that_was_through_before_the_new_core_starts_it(self):
        # 24 Dec: handover.py makes it with starts = 1 and no process, and the new core ended on it
        w = worker('a', 'b')
        ended(w, 'a', False)
        ended(w, 'b', True)
        w.starts, w.over, w.through = 1, True, True
        w.fixes.append({'tests': ['a'], 'install': False, 'only_failed': False})
        w.double_back()
        self.assertEqual(names(w.start.call_args.args[0]), ['a'])
        self.assertFalse(w.over)


if __name__ == '__main__': unittest.main()
