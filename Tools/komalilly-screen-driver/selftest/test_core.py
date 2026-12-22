# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/core.py: snapshots of the driver's code are whole or not there at all, a core that can't run is refused, and a
run whose launcher is gone cuts itself off. python -m unittest discover selftest"""
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

from driver import core
from driver.home import HOME


def copy_of_driver():
    """The driver's code in a folder of its own, to be changed by a test."""
    root = Path(tempfile.mkdtemp(prefix='core-root-'))
    for name in core.FILES: shutil.copy(HOME / name, root / name)
    for folder in core.FOLDERS: shutil.copytree(HOME / folder, root / folder, ignore=shutil.ignore_patterns('__pycache__'))
    for folder in core.OUTSIDE_FOLDERS: shutil.copytree(HOME / folder, root / folder, ignore=shutil.ignore_patterns('__pycache__'))
    for name in core.OUTSIDE_FILES: shutil.copy(HOME / name, root / name)
    return root


class Core(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='core-out-'))
        self.root = copy_of_driver()

    def made(self): return sorted(p.name for p in (self.out / 'core').iterdir()) if (self.out / 'core').exists() else []

    def test_a_snapshot_is_whole_and_the_same_code_gives_the_same_one(self):
        first = core.snapshot(self.out, self.root)
        place = core.folder(self.out, first)
        self.assertTrue(core.is_whole(place, first))
        self.assertEqual((place / 'run.py').read_bytes(), (self.root / 'run.py').read_bytes())
        self.assertEqual(core.snapshot(self.out, self.root), first)
        self.assertEqual(self.made(), [first], 'only the snapshot itself, no part left over')

    def test_a_folder_windows_holds_for_a_moment_is_tried_again(self):
        real, tries = os.rename, []

        def refused_twice(*names):
            tries.append(names)
            if len(tries) < 3: raise PermissionError(13, 'Access is denied')
            return real(*names)
        with mock.patch.object(core.os, 'rename', refused_twice): made = core.snapshot(self.out, self.root)
        self.assertEqual((len(tries), self.made()), (3, [made]))

    def test_one_it_never_lets_go_of_is_said_and_leaves_nothing(self):
        with mock.patch.object(core.os, 'rename', side_effect=PermissionError(13, 'Access is denied')), mock.patch.object(core.disk, 'PATIENCE', .3), \
                self.assertRaises(core.CoreError) as said: core.snapshot(self.out, self.root)
        self.assertIn('no snapshot of the driver could be made', str(said.exception))
        self.assertEqual(self.made(), [])

    def test_changed_code_gets_a_snapshot_of_its_own_and_the_old_one_stays(self):
        first = core.snapshot(self.out, self.root)
        with open(self.root / 'driver' / 'home.py', 'a', encoding='utf8') as f: f.write('\n# changed\n')
        second = core.snapshot(self.out, self.root)
        self.assertNotEqual(first, second)
        self.assertEqual(self.made(), sorted([first, second]))

    def test_code_that_can_not_run_is_refused_and_leaves_nothing(self):
        (self.root / 'driver' / 'broken.py').write_text('def oops(:\n', encoding='utf8')
        with self.assertRaises(core.CoreError) as said: core.snapshot(self.out, self.root)
        self.assertIn('can not run', str(said.exception))
        self.assertIn(str(self.root / 'driver' / 'broken.py'), str(said.exception), 'it should say where, as a person finds it')
        self.assertNotIn(str(self.out), str(said.exception), 'not where the copy was made')
        self.assertEqual(self.made(), [], 'nothing of it may be left')

    def test_a_file_that_keeps_changing_is_not_copied_half(self):
        path, stop = self.root / 'driver' / 'home.py', threading.Event()

        def keep_saving():
            n = 0
            while not stop.is_set():
                with open(path, 'a', encoding='utf8') as f: f.write(f'\n# {n}\n')
                n += 1
                time.sleep(.1)
        saver = threading.Thread(target=keep_saving)
        saver.start()
        try:
            with self.assertRaises(core.CoreError) as said: core.snapshot(self.out, self.root)
        finally:
            stop.set(); saver.join()
        self.assertIn('being changed', str(said.exception))
        self.assertEqual(self.made(), [])

    def test_the_trial_runs_the_snapshot_itself_not_the_driver_folder(self):
        # a snapshot whose own code says something the folder's doesn't: the trial must see it
        (self.root / 'driver' / 'only_here.py').write_text('raise SystemExit("this is the snapshot speaking")\n', encoding='utf8')
        with self.assertRaises(core.CoreError) as said: core.snapshot(self.out, self.root)
        self.assertIn('this is the snapshot speaking', str(said.exception))

    def test_tidy_keeps_those_in_use_and_the_newest(self):
        made = []
        for n in range(6):
            with open(self.root / 'driver' / 'home.py', 'a', encoding='utf8') as f: f.write(f'\n# {n}\n')
            made.append(core.snapshot(self.out, self.root))
            time.sleep(.05)
        core.tidy(self.out, {made[0]})
        self.assertEqual(self.made(), sorted([made[0], *made[-core.KEEP:]]))

    def test_a_run_whose_launcher_is_gone_cuts_itself_off(self):
        # the launcher: a program that starts "the run" (one that only watches it) and then waits
        run = "import sys, time; sys.path.insert(0, sys.argv[1]); from driver import core; core.watch_launcher(); time.sleep(120)"
        launcher = ("import os, subprocess, sys, time\n"
                    "env = {**os.environ, 'SCREEN_DRIVER_LAUNCHER': str(os.getpid())}\n"
                    f"p = subprocess.Popen([sys.executable, '-c', {run!r}, sys.argv[1]], env=env)\n"
                    "print(p.pid, flush=True); time.sleep(120)\n")
        started = subprocess.Popen([sys.executable, '-c', launcher, str(HOME)], stdout=subprocess.PIPE, text=True)
        child = int(started.stdout.readline())
        time.sleep(2)
        self.assertTrue(alive(child), 'the run should be going while its launcher is there')
        started.kill(); started.wait(10); started.stdout.close()
        end = time.time() + 15
        while alive(child) and time.time() < end: time.sleep(.2)
        self.assertFalse(alive(child), 'the run went on without its launcher')


def alive(pid):
    if os.name == 'nt':
        said = subprocess.run(['tasklist', '/FI', f'PID eq {pid}', '/NH'], capture_output=True, text=True).stdout
        return str(pid) in said
    try: os.kill(pid, 0); return True
    except OSError: return False


if __name__ == '__main__': unittest.main()
