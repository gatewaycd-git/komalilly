# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The rules between flags (INVENTORY.md, section 1), through the real command line: each mistake is refused in plain
words and nothing is run. The driver runs from a copy in a folder of its own, with a made-up project and no
devices.yaml, so nothing here can reach a device or build an app. python -m unittest discover selftest"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

from driver import core
from driver.home import HOME


class Flags(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = Path(tempfile.mkdtemp(prefix='flags-root-'))
        for name in core.FILES: shutil.copy(HOME / name, cls.root / name)
        for folder in core.FOLDERS: shutil.copytree(HOME / folder, cls.root / folder, ignore=shutil.ignore_patterns('__pycache__'))
        for folder in core.OUTSIDE_FOLDERS: shutil.copytree(HOME / folder, cls.root / folder, ignore=shutil.ignore_patterns('__pycache__'))
        for name in core.OUTSIDE_FILES: shutil.copy(HOME / name, cls.root / name)
        (cls.root / 'projects' / 'made-up').mkdir(parents=True)
        (cls.root / 'projects' / 'made-up' / 'project.yaml').write_text('name: Made up\napp: com.example.madeup\n', encoding='utf8')
        cls.env = {k: v for k, v in os.environ.items() if not k.startswith('SCREEN_DRIVER_')}
        cls.env['PYTHONDONTWRITEBYTECODE'] = '1'

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='flags-out-'))

    def run_py(self, *args):
        done = subprocess.run([sys.executable, str(self.root / 'run.py'), *args, '--out', str(self.out)], cwd=self.root, env=self.env,
                              capture_output=True, text=True, encoding='utf8', errors='replace', timeout=120, stdin=subprocess.DEVNULL)
        return done.returncode, done.stdout + done.stderr

    def refused(self, words, *args):
        code, said = self.run_py(*args)
        self.assertNotEqual(code, 0, said)
        self.assertIn(words, said)
        self.assertFalse((self.out / 'points.jsonl').exists() and 'started' in (self.out / 'points.jsonl').read_text(encoding='utf8')
                         and not self.going, 'a run was started')

    going = False

    def a_run_is_going_on(self):
        """points.jsonl of a run that began, and its sign of life from a program that lives: this one."""
        first = {'event': 'started', 'at': '10:00:00', 'run': 'today', 'devices': ['phone'], 'absent': [], 'tests': {},
                 'jobs': {'phone': {'serial': 'emulator-5554', 'tests': []}}, 'options': {'project': str(self.root / 'projects' / 'made-up'), 'given': {}}}
        (self.out / 'points.jsonl').write_text(json.dumps(first) + '\n', encoding='utf8')
        (self.out / 'alive').write_text(str(os.getpid()), encoding='utf8')
        os.utime(self.out / 'alive', (time.time(), time.time()))
        self.going = True

    # --- no run needed
    def test_a_flag_nobody_knows_stops_everything(self):
        self.refused('unrecognized arguments: --fixd', '--fixd', 'a')

    def test_pause_and_resume_not_both(self):
        self.refused('--pause or --resume, not both', '--pause', '--resume')

    def test_pause_goes_alone(self):
        self.refused('--pause and --resume are given by themselves', '--pause', 'some-test')

    def test_recheck_at_most_six(self):
        self.refused('--recheck takes how many times, 6 at most', '--recheck', '7', 'a')

    def test_install_needs_a_command(self):
        self.refused('--install needs a command with {serial} in it', '--install', 'a')

    def test_exclude_is_not_ignored_by_a_core_swap(self):
        self.refused('--exclude-devices does not go with --core', '-x', 'phone', '--core')

    def test_exclude_goes_with_a_start(self):
        self.refused('--exclude-devices goes with the start of a run', '-x', 'phone', '--wait')

    def test_reports_go_with_a_start_or_alone(self):
        self.refused('--report-html and --report-json go with the start of a run', '--report-html', '--fixed')

    def test_update_needs_sanity_and_a_device(self):
        self.refused('--update goes with --sanity and -d', '--update')

    def test_nothing_to_report_on(self):
        self.refused('there is no run to report on', '--report-json')

    def test_again_with_no_results(self):
        self.refused('there are no results yet to go on from', '--again')

    # --- what needs a run that is going on
    def test_fixed_without_a_run(self):
        self.refused('no run is going on: --again does what did not pass', '--fixed')

    def test_add_without_a_run(self):
        self.refused('no run is going on: start one with these tests', '--add', 'a')

    def test_remove_without_a_run(self):
        self.refused('no run is going on', '--remove', 'a')

    def test_core_without_a_run(self):
        self.refused('no run is going on: the next run takes the driver as it is then', '--core')

    def test_pause_without_a_run_is_said_and_no_mistake(self):
        code, said = self.run_py('--pause')
        self.assertEqual((code, said.strip()), (0, 'no run is going on, so there is nothing to pause'))

    def test_resume_without_any_run_is_said_and_no_mistake(self):
        code, said = self.run_py('--resume')
        self.assertEqual((code, said.strip()), (0, 'nothing is paused: there was no run yet'))

    # --- while a run is going on
    def test_again_while_a_run_is_going_on(self):
        self.a_run_is_going_on()
        self.refused('a run is going on: --fixed does again what failed in it, --add gives it more', '--again')

    def test_from_goes_with_the_start_of_a_run(self):
        self.a_run_is_going_on()
        self.refused('--from goes with the start of a run', '--add', 'a', '--from', '3')

    def test_the_places_in_the_line_start_at_1(self):
        self.a_run_is_going_on()
        self.refused('--place 0: the places in the line start at 1, which is next', '--add', 'a', '--place', '0')

    def test_a_password_is_not_added_to_a_run(self):
        self.a_run_is_going_on()
        self.refused('a password goes with the start of a run', '--add', 'a', '-s', 'KOMGA_PASSWORD=x')

    def test_set_takes_name_equals_value(self):
        self.refused('--set takes NAME=value, not oops', '-s', 'oops', 'a')


if __name__ == '__main__': unittest.main()
