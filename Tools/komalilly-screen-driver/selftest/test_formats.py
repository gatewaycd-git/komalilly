# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Checks between the parts (frame.py, FRAME-PLAN.md step 4): each part says which version of each shared format it
speaks; a part version, an instruction or a core that speaks another one than the run is refused, in plain words,
before anything is misread, and the run goes on as it is. python -m unittest discover selftest"""
import contextlib
import io
import json
import os
import tempfile
import time
import unittest
from pathlib import Path

import frame
from driver import home
from driver.home import HOME
from selftest.pretend import setup
from selftest.test_frame import fresh
from selftest.test_pretend import QUICK, events, points, until


def root_with(**parts):
    root = Path(tempfile.mkdtemp(prefix='formats-'))
    (root / 'parts').mkdir()
    for name, text in parts.items(): (root / 'parts' / f'{name}.py').write_text(text, encoding='utf8')
    return root


class Formats(unittest.TestCase):
    def test_the_driver_s_own_parts_agree(self):
        self.assertEqual(frame.formats(), {'actions': 1, 'device': 1, 'flags': 1, 'frame': 2, 'points': 1, 'tests': 1})
        self.assertEqual(home.formats(), {**frame.formats(), 'run': 1, 'told': 1}, "with the run's own packages")

    def test_speaks_is_read_without_running_the_part(self):
        root = root_with(a="raise SystemExit('ran')\nSPEAKS = {'told': 2}\n")
        self.assertEqual(frame.speaks(root / 'parts' / 'a.py'), {'told': 2})
        self.assertEqual(frame.speaks(root_with(b='x = 1\n') / 'parts' / 'b.py'), {})
        with self.assertRaises(ValueError): frame.speaks(root_with(c="SPEAKS = {'told': 'one'}\n") / 'parts' / 'c.py')

    def test_parts_of_one_code_that_disagree_are_refused_with_both_named(self):
        root = root_with(a="SPEAKS = {'told': 1}\n", b="SPEAKS = {'told': 2, 'points': 1}\n")
        with self.assertRaises(ValueError) as said: frame.formats(root)
        self.assertEqual(str(said.exception), 'parts/b.py speaks told 2, parts/a.py speaks told 1')

    def test_a_part_that_says_nothing_speaks_version_1(self):
        self.assertEqual(frame.differs({}, {'told': 1}), '')
        self.assertEqual(frame.differs({'told': 2}, {}), 'told 2 against 1')
        self.assertEqual(frame.differs({'points': 2, 'told': 1}, {'told': 3}), 'points 2 against 1; told 1 against 3')


class Frame(unittest.TestCase):
    def setUp(self):
        fresh()
        self.addCleanup(fresh)
        self.out = Path(tempfile.mkdtemp(prefix='formats-out-'))

    def test_a_version_that_speaks_another_format_is_refused_and_the_one_in_use_goes_on(self):
        frame.start(self.out)
        text = (HOME / 'parts' / 'tests.py').read_text(encoding='utf8')
        self.assertEqual(text.count("SPEAKS = {'tests': 1}"), 1, 'SPEAKS is not where this test changes it')
        version = frame.keep(self.out, 'tests', root_with(tests=text.replace("SPEAKS = {'tests': 1}", "SPEAKS = {'tests': 2}")))
        frame.write(self.out, {'tests': version, 'device': frame.id_of((HOME / 'parts' / 'device.py').read_bytes())})
        os.utime(self.out / frame.VERSIONS, ns=(time.time_ns(), time.time_ns() + 1_000_000))
        import parts.tests
        with contextlib.redirect_stdout(io.StringIO()) as said: used = frame.part('tests')
        self.assertIs(used, parts.tests)
        self.assertIn(f"the tests part {version} can not be used (ValueError: it speaks other formats than the run (tests 2 against 1, "
                      "its against the run's)): version ", said.getvalue())


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()

    def run_py(self, *args, **kw): return setup.run_py(self.root, *args, **kw)

    def test_a_line_in_another_format_is_not_taken_and_the_run_goes_on(self):
        run = self.run_py('slow', '-d', 'slow', wait=False)    # 12 seconds
        told = until(self.root, lambda told: events(told, 'begins'))
        self.assertEqual(told[0]['speaks'], {'actions': 1, 'device': 1, 'flags': 1, 'frame': 2, 'points': 1, 'run': 1, 'tests': 1, 'told': 1})
        line = {'format': 2, 'tests': ['slow'], 'install': False, 'recheck': None, 'only_failed': False, 'add': [], 'next': False, 'devices': []}
        with open(self.root / 'out' / 'fixed.jsonl', 'a', encoding='utf8') as f: f.write(json.dumps(line) + '\n')
        until(self.root, lambda told: events(told, 'not taken'))
        run.wait(180)
        told = points(self.root)
        self.assertEqual(events(told, 'not taken')[0]['why'], 'it is in format 2, and this run reads 1')
        self.assertEqual((events(told, 'fixed'), told[-1]['result']), ([], 'PASSED'))
        self.assertEqual(len(events(told, 'ends')), 1, 'nothing was done again')

    def test_a_newer_driver_tells_a_running_run_nothing_it_would_misread(self):
        run = self.run_py('slow', 'flaky', '-d', 'slow', wait=False)
        until(self.root, lambda told: events(told, 'begins'))
        for name in ('told', 'runner'):    # the driver's folder now writes its instructions in format 2
            path = self.root / 'running' / f'{name}.py'
            text = path.read_text(encoding='utf8')
            self.assertEqual(text.count("SPEAKS = {'told': 1"), 1, f'SPEAKS is not where this test changes it in {name}')
            path.write_text(text.replace("SPEAKS = {'told': 1", "SPEAKS = {'told': 2"), encoding='utf8')
        code, said = self.run_py('--add', 'short')
        self.assertNotEqual(code, 0)
        self.assertIn('the run was told nothing: it reads instructions in format 1, this driver writes 2', said)
        code, said = self.run_py('--core')
        self.assertNotEqual(code, 0)
        self.assertIn("the run goes on as it is: the driver as it is now speaks other formats than the run (told 1 against 2", said)
        run.wait(180)
        told = points(self.root)
        self.assertFalse(Path(self.root, 'out', 'fixed.jsonl').exists() and Path(self.root, 'out', 'fixed.jsonl').read_text(encoding='utf8').strip())
        self.assertEqual((events(told, 'carried on'), told[-1]['event']), ([], 'done'))
        self.assertNotIn('short', [p['test'] for p in events(told, 'begins')])


if __name__ == '__main__': unittest.main()
