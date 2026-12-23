# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --fixed, and a device that left the run before its test had a result: nothing had failed, and it could not be
told to come back (23 Dec). python -m unittest discover selftest"""
import types
import unittest
from unittest import mock

from actions import fixed


def ends(device, test, result): return {'event': 'ends', 'device': device, 'test': test, 'result': result}


GONE = [ends('phone', 'reading', 'passed'), {'event': 'begins', 'device': 'tablet', 'test': 'reading'},
        {'event': 'left', 'device': 'tablet', 'why': 'the emulator is gone'}, {'event': 'left', 'device': 'phone', 'why': ''}]


class Fixed(unittest.TestCase):
    def told(self, points, tests=(), devices=None):
        """What the run is told, or the words it ends with."""
        a = types.SimpleNamespace(out='out', fixed=list(tests), device=devices)
        jobs = {'reading': types.SimpleNamespace(name='reading', file='tests/reading.yaml')}
        with mock.patch.object(fixed.cases, 'points', return_value=points), mock.patch.object(fixed.cases, 'running', return_value=True), \
                mock.patch.object(fixed, 'jobs_of', return_value=jobs), mock.patch.object(fixed, 'tell_run', return_value=True) as tell:
            try: fixed.fixed(a)
            except SystemExit as e: return str(e)
            return tell.call_args.args[-1]

    def test_a_device_that_left_comes_back_though_no_test_failed(self):
        self.assertEqual(self.told(GONE), {'tests': []})
        self.assertEqual(self.told(GONE, devices=['all']), {'tests': []})
        self.assertEqual(self.told(GONE, ['reading'], ['tablet']), {'tests': []})

    def test_one_that_left_because_it_was_through_or_went_on_is_not_gone(self):
        self.assertEqual(fixed.gone(GONE), ['tablet'])
        self.assertEqual(fixed.gone([*GONE, {'event': 'begins', 'device': 'tablet', 'test': 'reading'}]), [])
        self.assertIn('none of these has failed', self.told(GONE, devices=['phone']))

    def test_what_failed_is_done_again_as_before(self):
        self.assertEqual(self.told([ends('phone', 'reading', 'did not pass')]), {'tests': ['reading']})


if __name__ == '__main__': unittest.main()
