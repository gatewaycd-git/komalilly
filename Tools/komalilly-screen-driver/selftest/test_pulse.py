# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""running/pulse.py: an emulator that freezes is noticed, and nothing else is taken for that. python -m unittest discover selftest"""
import itertools
import unittest
from unittest import mock

from driver.droid import Dev
from running.pulse import Pulse

WELL, FROZEN, GONE = 'ACTIVITY MANAGER SETTINGS', None, ''


class Freezes(unittest.TestCase):
    def after(self, *answers, devices='List of devices attached\nemulator-5562\tdevice\n'):
        pulse = Pulse('emulator-5562', lambda: True)
        with mock.patch('driver.health.ask', side_effect=answers), mock.patch('driver.health.adb_says', return_value=devices):
            for _ in answers: pulse.look()
        return pulse

    def test_three_looks_without_an_answer(self):
        self.assertTrue(self.after(WELL, FROZEN, FROZEN, FROZEN).frozen)

    def test_android_that_hangs_behind_an_adb_that_answers(self):
        self.assertTrue(self.after(WELL, *['*** SERVICE TIMEOUT ***'] * 3).frozen)

    def test_a_busy_moment_is_no_freeze(self):
        self.assertFalse(self.after(WELL, FROZEN, FROZEN, WELL, FROZEN, FROZEN).frozen)

    def test_one_that_is_still_starting_is_waited_for(self):
        self.assertFalse(self.after(FROZEN, FROZEN, FROZEN, FROZEN).frozen)

    def test_one_that_is_started_again_has_to_come_up_first(self):
        self.assertFalse(self.after(WELL, FROZEN, GONE, FROZEN, FROZEN, FROZEN).frozen)

    def test_an_adb_that_hangs_is_not_the_emulators_fault(self):
        self.assertFalse(self.after(WELL, FROZEN, FROZEN, FROZEN, FROZEN, devices='').frozen)

    def test_after_its_restart_it_counts_anew(self):
        pulse = self.after(WELL, FROZEN, FROZEN, FROZEN).begin()
        self.assertEqual((False, False, 0), (pulse.frozen, pulse.seen, pulse.missed))


class Sluggish(unittest.TestCase):
    def said(self, secs, answer=WELL):
        d = Dev.__new__(Dev); d.adb = lambda *a, **k: answer
        with mock.patch('driver.droid.time.time', side_effect=itertools.count(0, secs)): return d.sluggish()

    def test_one_that_answers_at_once_goes_on(self): self.assertEqual('', self.said(.1))

    def test_one_that_takes_seconds_is_started_again_first(self): self.assertIn('slow to answer', self.said(4))

    def test_one_that_does_not_answer(self): self.assertIn('hangs', self.said(.1, answer=''))


if __name__ == '__main__': unittest.main()
