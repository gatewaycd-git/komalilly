# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What a run writes, read back (INVENTORY.md, section 3): out/points.jsonl as --wait, --again, --resume and the viewer
read it. python -m unittest discover selftest"""
import contextlib
import io
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from driver import cases
from running import remedies
from running.choosing import refuse_busy

START = {'event': 'started', 'at': '10:00:00', 'run': '2026-12-21', 'devices': ['phone'], 'absent': ['tcl'],
         'jobs': {'phone': {'serial': 's1', 'tests': []}}}


def check(device, test, result, why='', fix=0, check='the page opens'):
    return {'at': '10:01:00', 'device': device, 'test': test, 'check': check, 'result': result, 'why': why, 'fix': fix, 'step': 2, 'picture': ''}


def ends(device, test, result='passed', at='10:02:00'): return {'event': 'ends', 'at': at, 'device': device, 'test': test, 'result': result}
def begins(device, test): return {'event': 'begins', 'at': '10:00:30', 'device': device, 'test': test}


class Points(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='points-out-'))

    def write(self, *points, tail=''):
        (self.out / 'points.jsonl').write_text(''.join(json.dumps(p) + '\n' for p in points) + tail, encoding='utf8')

    def test_no_file_is_no_run(self):
        self.assertIsNone(cases.points(self.out))

    def test_a_half_written_last_line_is_left_out(self):
        self.write(START, tail='{"event": "beg')
        self.assertEqual(cases.points(self.out), [START])

    def test_a_device_that_joined_counts_as_one_the_run_began_with(self):
        self.write(START, {'event': 'joined', 'at': '10:05:00', 'device': 'tcl', 'serial': 's2'})
        first = cases.points(self.out)[0]
        self.assertEqual(first['jobs']['tcl'], {'serial': 's2', 'tests': []})
        self.assertEqual((first['devices'], first['absent']), (['phone', 'tcl'], []))


class CutOff(unittest.TestCase):
    def test_what_passed_counts_what_was_cut_off_in_does_not(self):
        told = [START, begins('phone', 'a'), ends('phone', 'a'), begins('phone', 'b')]
        self.assertEqual(cases.through(told), {('phone', 'a')})

    def test_a_pass_that_still_owes_a_pass_does_not_count(self):
        told = [START, begins('phone', 'a'), ends('phone', 'a'), {'event': 'owes', 'device': 'phone', 'tests': {'a': 1}}]
        self.assertEqual(cases.through(told), set())

    def test_a_failure_does_not_count(self):
        self.assertEqual(cases.through([START, begins('phone', 'a'), ends('phone', 'a', 'did not pass')]), set())


class Pause(unittest.TestCase):
    def test_the_last_pause_says_which_devices(self):
        told = [START, {'event': 'paused', 'devices': ['phone']}, {'event': 'paused', 'devices': []}]
        self.assertEqual(cases.paused(told), [])
        self.assertEqual(cases.paused(told[:2]), ['phone'])

    def test_resting_only_while_rests_is_the_last_word(self):
        rests = {'event': 'rests', 'at': '10:03:00'}
        self.assertEqual(cases.resting([START, rests]), rests)
        self.assertIsNone(cases.resting([START, rests, {'event': 'paused', 'devices': []}]))
        self.assertIsNone(cases.resting([START, rests, {'event': 'done', 'result': 'PASSED'}]))


class News(unittest.TestCase):
    def test_the_same_failure_on_two_devices_is_told_for_each(self):
        new = cases.news([START, check('phone', 'a', 'FAIL', 'gone'), check('tablet', 'a', 'FAIL', 'gone')], set())
        self.assertEqual(len(new), 2)

    def test_the_same_check_stuck_for_another_reason_is_told_again(self):
        new = cases.news([START, check('phone', 'a', 'STUCK', 'no answer'), check('phone', 'a', 'STUCK', 'shade down')], set())
        self.assertEqual(len(new), 2)

    def test_the_same_failure_once_more_is_not_news_but_after_a_fix_it_is(self):
        told = [START, check('phone', 'a', 'FAIL', 'gone'), check('phone', 'a', 'FAIL', 'gone')]
        self.assertEqual(len(cases.news(told, set())), 1)
        self.assertEqual(len(cases.news([*told, check('phone', 'a', 'FAIL', 'gone', fix=1)], set())), 2)

    def test_restarts_put_backs_departures_results_and_the_end_are_told(self):
        told = [START, {'event': 'again', 'at': '10:01', 'device': 'phone', 'why': 'hung', 'gave_up': False},
                {'event': 'module', 'at': '10:02', 'device': 'phone', 'why': 'could not put back'},
                {'event': 'left', 'at': '10:03', 'device': 'phone', 'why': 'gone', 'finished': False},
                ends('phone', 'a'), {'event': 'done', 'at': '10:04', 'result': 'PASSED'}]
        kinds = sorted(p.get('event') for p in cases.news(told, set()).values())
        self.assertEqual(kinds, ['again', 'done', 'ends', 'left', 'module'])

    def test_a_device_that_asks_somebody_and_a_core_that_failed_are_told(self):
        told = [START, {'event': 'asks', 'at': '10:01', 'device': 'phone', 'why': 'answer it on the device'},
                {'event': 'core failed', 'at': '10:02', 'to': 'b2', 'back_to': 'a1', 'why': 'the new core b2 ended'}]
        self.assertEqual([p['event'] for p in cases.news(told, set()).values()], ['asks', 'core failed'])

    def test_a_device_that_left_having_done_all_is_no_news(self):
        self.assertEqual(cases.news([START, {'event': 'left', 'at': '10:03', 'device': 'phone', 'why': '', 'finished': True}], set()), {})

    def test_what_was_told_already_is_not_told_again(self):
        told = [START, check('phone', 'a', 'FAIL', 'gone')]
        self.assertEqual(cases.news(told, set(cases.news(told, set()))), {})

    def test_a_pass_is_no_news(self):
        self.assertEqual(cases.news([START, check('phone', 'a', 'PASS')], set()), {})


class AtWork(unittest.TestCase):
    """Which devices --look has to leave alone."""
    RUN = {'event': 'started', 'at': '10:00', 'jobs': {'phone': {'serial': 's1', 'tests': []}, 'tablet': {'serial': 's2', 'tests': []}}}

    def of(self, *points): return cases.at_work([self.RUN, *points])

    def test_from_its_start_to_its_end_also_between_tests_and_as_it_reads_what_it_was_told(self):
        begins, ended = {'event': 'begins', 'device': 'phone', 'test': 'a'}, ends('phone', 'a')
        for points in ((), (begins,), (begins, ended), (begins, ended, {'event': 'left', 'device': 'phone', 'finished': False, 'why': ''})):
            self.assertEqual(self.of(*points), ['phone', 'tablet'])

    def test_free_once_it_is_through_left_in_trouble_or_was_given_up(self):
        for last in ({'event': 'left', 'finished': True, 'why': ''}, {'event': 'left', 'finished': False, 'why': 'gone'}, {'event': 'again', 'gave_up': True, 'why': 'hung'}):
            self.assertEqual(self.of({**last, 'device': 'phone'}), ['tablet'])

    def test_a_paused_one_ends_its_test_first(self):
        begins, pause = {'event': 'begins', 'device': 'phone', 'test': 'a'}, {'event': 'paused', 'devices': ['phone']}
        self.assertEqual(self.of(begins, pause), ['phone', 'tablet'])
        self.assertEqual(self.of(begins, pause, ends('phone', 'a')), ['tablet'])

    def test_look_refuses_only_devices_at_work(self):
        with mock.patch.object(cases, 'points', return_value=[self.RUN]), mock.patch.object(cases, 'running', return_value=True):
            with self.assertRaises(SystemExit) as no: refuse_busy('out', {'phone': 's1'})
            self.assertIn('nothing was looked at: phone is in the middle', str(no.exception))
            with self.assertRaises(SystemExit): refuse_busy('out', {'by another name': 's2'})
            refuse_busy('out', {'tcl': 's3'})
        with mock.patch.object(cases, 'points', return_value=[self.RUN]), mock.patch.object(cases, 'running', return_value=False):
            refuse_busy('out', {'phone': 's1'})


class Wait(unittest.TestCase):
    """--wait: what it ends with. Only the ending is tested here; its two-second looking stays as it is."""

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='wait-out-'))

    def wait(self, *points):
        (self.out / 'points.jsonl').write_text(''.join(json.dumps(p) + '\n' for p in points), encoding='utf8')
        said = io.StringIO()
        with contextlib.redirect_stdout(said), mock.patch.object(remedies, 'read', return_value=[]), mock.patch.object(cases, 'case', return_value='(the case)'):
            code = cases.wait(self.out)
        return code, said.getvalue()

    def test_a_run_that_passed_ends_with_0_and_says_who_was_not_there(self):
        code, said = self.wait(START, ends('phone', 'a'), {'event': 'done', 'at': '10:04', 'result': 'PASSED'})
        self.assertEqual(code, 0)
        self.assertIn('the run is over: PASSED; not connected, so not tested: tcl', said)

    def test_in_a_long_run_nothing_is_told_twice(self):
        # "android10 again" comes first in the alphabet: it was forgotten each time the list was full
        again = {'event': 'again', 'at': '10:01:30', 'device': 'android10', 'gave_up': False, 'why': 'adb no longer finds it'}
        many = [ends('tablet', f'test {i}') for i in range(2100)]
        self.assertIn('android10 is started again', self.wait(START, again, *many)[1])
        code, said = self.wait(START, again, *many, ends('tablet', 'the last'))
        self.assertEqual((code, said.strip()), (0, 'tablet: the last passed at 10:02:00'))

    def test_of_runs_before_only_the_newest_are_kept(self):
        kept = cases.remembered([f'09:00:00 a {i}' for i in range(5)], ['10:00:00 a new'], '10:00:00 a ', most=2)
        self.assertEqual(kept, ['09:00:00 a 3', '09:00:00 a 4', '10:00:00 a new'])

    def test_a_failure_ends_with_1_and_the_whole_case_once(self):
        code, said = self.wait(START, check('phone', 'a', 'FAIL', 'gone'), check('tablet', 'a', 'FAIL', 'gone'))
        self.assertEqual(code, 1)
        self.assertEqual(said.count('(the case)'), 1)

    def test_a_device_that_asks_somebody_and_a_core_that_failed_end_it_with_1(self):
        code, said = self.wait(START, {'event': 'asks', 'at': '10:01', 'device': 'phone', 'why': 'answer it on the device'})
        self.assertEqual((code, said.strip()), (1, 'phone needs somebody at 10:01: answer it on the device'))
        code, said = self.wait(START, {'event': 'core failed', 'at': '10:02', 'to': 'b2', 'back_to': 'a1', 'why': 'the new core b2 ended'})
        self.assertEqual((code, said.strip()), (1, 'at 10:02: the new core b2 ended: the run goes on in core a1, which it had'))
        code, said = self.wait(START, {'event': 'core failed', 'at': '10:03', 'to': 'a1', 'back_to': '', 'why': 'and so did a1'})
        self.assertIn('--resume goes on with it', said)

    def test_what_it_told_is_remembered_for_the_next_wait(self):
        self.wait(START, check('phone', 'a', 'FAIL', 'gone'), {'event': 'done', 'at': '10:04', 'result': 'FAILED'})
        self.assertTrue(json.loads((self.out / 'told.json').read_text(encoding='utf8')))

    def test_a_run_that_is_cut_off_is_said_and_ends_with_1(self):
        (self.out / 'alive').write_text('', encoding='utf8')
        os.utime(self.out / 'alive', (0, 0))
        with mock.patch.object(cases, 'CUT_OFF', -1):
            code, said = self.wait(START, check('phone', 'a', 'PASS'))
        self.assertEqual(code, 1)
        self.assertIn('the run was cut off: --resume goes on with it', said)


if __name__ == '__main__': unittest.main()
