# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A run whose program is gone stops counting as going on at once, not a minute later (21 Dec: a run killed by timeout
took --add for a minute, "has already" for a test nobody would end). Without a program number, or when it can't be
told, only the time since the run's last sign counts, as before. python -m unittest discover selftest"""
import os
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

from driver import cases

BEGUN = [{'event': 'started'}, {'event': 'begins', 'device': 'phone', 'test': 'reading'}]


class Gone(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='gone-out-'))

    def sign(self, text, age=0):
        (self.out / 'alive').write_text(text, encoding='utf8')
        if age: os.utime(self.out / 'alive', (time.time() - age, time.time() - age))

    def test_a_program_that_ended_is_gone_at_once(self):
        ended = subprocess.Popen([sys.executable, '-c', 'pass'])
        ended.wait()
        self.sign(str(ended.pid))
        self.assertFalse(cases.running(self.out, BEGUN))

    def test_a_program_that_lives_is_going_on(self):
        self.sign(str(os.getpid()))
        self.assertTrue(cases.running(self.out, BEGUN))

    def test_without_a_number_the_time_counts_as_before(self):
        self.sign('')
        self.assertTrue(cases.running(self.out, BEGUN))
        self.sign('', age=cases.CUT_OFF + 5)
        self.assertFalse(cases.running(self.out, BEGUN))

    def test_a_living_program_that_gave_no_sign_for_long_is_not_going_on(self):
        self.sign(str(os.getpid()), age=cases.CUT_OFF + 5)
        self.assertFalse(cases.running(self.out, BEGUN))

    def test_a_run_that_said_done_is_over_whatever_its_program(self):
        self.sign(str(os.getpid()))
        self.assertFalse(cases.running(self.out, [*BEGUN, {'event': 'done'}]))


if __name__ == '__main__': unittest.main()
