# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --again takes over the last run's options, also those kept under another name than the command line's
(20 Dec: 'only_failed' crashed it), and leaves out one it doesn't know, saying so. python -m unittest discover selftest"""
import argparse
import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import run


def told(out, options):
    """A run that began and was cut off at once, with these options."""
    first = {'event': 'started', 'devices': ['phone'], 'absent': [], 'tests': {},
             'jobs': {'phone': {'serial': 'emulator-5554', 'tests': []}}, 'options': {**options, 'given': {}}}
    Path(out, 'points.jsonl').write_text(json.dumps(first) + '\n', encoding='utf8')


def asked(out):
    """The command line of `run.py --again`, as argparse leaves it."""
    return argparse.Namespace(out=out, device=None, given={}, app=None, stay=False, autopilot=False, project=None, fast=False,
                              recheck=None, recheck_failed=False, restart=False, verbose=False, cut_off=False)


class Again(unittest.TestCase):
    def setUp(self):
        self.out = tempfile.mkdtemp(prefix='again-out-')

    def test_options_under_another_name_are_taken_over(self):
        told(self.out, {'app': 'app.x', 'stay': False, 'autopilot': True, 'project': 'p', 'fast': False, 'recheck': 2,
                        'only_failed': True, 'restart': False, 'verbose': False})
        a = asked(self.out)
        with contextlib.redirect_stdout(io.StringIO()): run.last_run(a)
        self.assertTrue(a.recheck_failed)
        self.assertEqual(a.recheck, 2)
        self.assertTrue(a.autopilot)
        self.assertEqual(a.device, ['emulator-5554=phone'])

    def test_an_option_nobody_knows_is_left_out_and_said(self):
        told(self.out, {'app': 'app.x', 'something_new': 1})
        a = asked(self.out)
        said = io.StringIO()
        with contextlib.redirect_stdout(said): run.last_run(a)
        self.assertIn('something_new', said.getvalue())
        self.assertFalse(hasattr(a, 'something_new'))


if __name__ == '__main__': unittest.main()
