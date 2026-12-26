# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --fixed, and a device that left the run before its test had a result: nothing had failed, and it could not be
told to come back (23 Dec). python -m unittest discover selftest"""
import types
import unittest
from unittest import mock

from actions import fixed


RUN = {'event': 'started', 'jobs': {'phone': {'serial': 's1'}, 'tablet': {'serial': 's2'}}}


def ends(device, test, result): return {'event': 'ends', 'device': device, 'test': test, 'result': result}


GONE = [RUN, ends('phone', 'reading', 'passed'), {'event': 'begins', 'device': 'tablet', 'test': 'reading'},
        {'event': 'left', 'device': 'tablet', 'why': 'the emulator is gone'}, {'event': 'left', 'device': 'phone', 'why': ''}]


class Fixed(unittest.TestCase):
    def told(self, points, tests=(), devices=None):
        """What the run is told, or the words it ends with."""
        a = types.SimpleNamespace(out='out', fixed=list(tests), device=devices)
        jobs = {name: types.SimpleNamespace(name=name, file=f'tests/{name}.yaml') for name in ('reading', 'other')}
        points = points if points[0] is RUN else [RUN, *points]
        with mock.patch.object(fixed.cases, 'points', return_value=points), mock.patch.object(fixed.cases, 'running', return_value=True), \
                mock.patch.object(fixed, 'jobs_of', return_value=jobs), mock.patch.object(fixed, 'tell_run', return_value=True) as tell:
            try: fixed.fixed(a)
            except SystemExit as e: return str(e)
            return tell.call_args.args[-1]

    def test_a_device_that_left_comes_back_though_no_test_failed(self):
        self.assertEqual(self.told(GONE), {'tests': [], 'devices': []})
        self.assertEqual(self.told(GONE, devices=['all']), {'tests': [], 'devices': []})
        self.assertEqual(self.told(GONE, devices=['tablet']), {'tests': [], 'devices': ['tablet']})

    def test_one_that_left_because_it_was_through_or_went_on_is_not_gone(self):
        self.assertEqual(fixed.gone(GONE), ['tablet'])
        self.assertEqual(fixed.gone([*GONE, {'event': 'begins', 'device': 'tablet', 'test': 'reading'}]), [])
        self.assertIn('none of these has failed', self.told(GONE, devices=['phone']))

    def test_what_failed_is_done_again_as_before(self):
        self.assertEqual(self.told([ends('phone', 'reading', 'did not pass')]), {'tests': ['reading'], 'devices': [], 'anew': {}})

    def test_with_devices_only_what_failed_on_those(self):
        both = [ends('phone', 'reading', 'did not pass'), ends('tablet', 'other', 'did not pass')]
        self.assertEqual(self.told(both, devices=['phone']), {'tests': ['reading'], 'devices': ['phone'], 'anew': {}})
        self.assertEqual(self.told(both)['tests'], ['other', 'reading'])
        self.assertIn('nokia is not in this run', self.told(both, devices=['nokia']))

    def test_a_name_the_run_does_not_have_is_said_and_nothing_is_told(self):
        self.assertIn('told nothing: it has no test raeding', self.told([ends('phone', 'reading', 'did not pass')], ['reading', 'raeding']))

    def test_one_that_passed_is_done_once_more_where_it_is_over_or_going_on(self):
        points = [ends('phone', 'reading', 'passed'), {'event': 'begins', 'device': 'tablet', 'test': 'reading'}]
        self.assertEqual(self.told(points, ['reading'])['anew'], {'phone': ['reading'], 'tablet': ['reading']})
        self.assertEqual(self.told(points, ['reading'], ['phone'])['anew'], {'phone': ['reading']})

    def test_where_it_passed_it_is_left_alone_when_it_failed_somewhere_else(self):
        points = [ends('phone', 'reading', 'passed'), ends('tablet', 'reading', 'did not pass')]
        self.assertEqual(self.told(points, ['reading']), {'tests': ['reading'], 'devices': [], 'anew': {}})
        self.assertEqual(self.told(points, ['reading'], ['phone']), {'tests': [], 'devices': ['phone'], 'anew': {'phone': ['reading']}})

    def test_one_still_to_come_is_told_too_so_that_it_is_read_afresh(self):
        self.assertEqual(self.told([ends('phone', 'reading', 'passed')], ['other']), {'tests': ['other'], 'devices': [], 'anew': {}})

    def test_one_that_failed_and_is_being_done_again_still_counts_as_failed(self):
        self.assertEqual(self.told([ends('phone', 'reading', 'did not pass'), {'event': 'begins', 'device': 'phone', 'test': 'reading'}])['tests'], ['reading'])


if __name__ == '__main__': unittest.main()
