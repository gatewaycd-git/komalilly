# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Whether the app crashed is only said to be known when the device could be asked (23 Dec: with the device gone, "the app
did not crash" passed). python -m unittest discover selftest"""
import contextlib
import io
import unittest
from unittest import mock

from parts import tests


def device(crashes=(), lost='', boot='boot-1', checks=()):
    d = mock.Mock(checks=[{'result': r} for r in checks], boot=boot)
    d.crashes.return_value = list(crashes)
    d.lost.return_value = lost
    return d


class WhetherItCrashed(unittest.TestCase):
    def ask(self, d):
        with contextlib.redirect_stdout(io.StringIO()) as said: found = tests.whether_it_crashed(d)
        return found, said.getvalue()

    def test_no_crash_in_the_log_passes(self):
        d = device()
        self.assertEqual(self.ask(d)[0], [])
        d.check.assert_called_once_with('the app did not crash', True, [])

    def test_a_crash_fails_and_is_handed_on(self):
        d = device(crashes=['Process: app.example, PID 1'])
        self.assertEqual(self.ask(d)[0], ['Process: app.example, PID 1'])
        d.check.assert_called_once_with('the app did not crash', False, ['Process: app.example, PID 1'])

    def test_with_the_device_gone_it_can_not_be_told(self):
        d = device(lost='the device does not answer')
        self.assertEqual(self.ask(d)[0], [])
        d.check.assert_not_called()
        d.add.assert_called_once_with('the app did not crash', 'STUCK', 'the device does not answer')

    def test_a_test_that_is_stuck_already_says_so_once(self):
        d = device(lost='the device does not answer', checks=['PASS', 'STUCK'])
        self.assertIn('can not be told', self.ask(d)[1])
        d.check.assert_not_called(); d.add.assert_not_called()

    def test_a_test_that_never_began_did_not_pass_it_either(self):
        d = device(boot='')
        self.ask(d)
        d.check.assert_not_called()
        d.add.assert_called_once_with('the app did not crash', 'STUCK', 'the device went before the test began')

    def test_a_crash_before_the_device_went_is_not_lost(self):
        """The check can't fail on a device that is gone (Droid.add stops there): it is said in the log."""
        found, said = self.ask(device(crashes=['>>> app.example <<<'], lost='the device was restarted during the test'))
        self.assertEqual(found, [], 'the app is not opened again on a device that is not there')
        self.assertIn('>>> app.example <<<', said)


if __name__ == '__main__':
    unittest.main()
