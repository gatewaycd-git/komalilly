# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""watch-out.py only looks: after it showed a run, every file is as it was, and no new one is there; also beside it.
python -m unittest discover selftest"""
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent.parent


def state(folder):
    """{path: (size, time it was changed, content)} of everything in it."""
    return {str(p.relative_to(folder)): (p.stat().st_size, p.stat().st_mtime_ns, p.read_bytes()) for p in Path(folder).rglob('*') if p.is_file()}


def a_run(out):
    """A finished run, as run.py writes it: with checks, a switch of driver code, a refusal and a device that moved."""
    lines = [
        {'event': 'started', 'owes': True, 'run': '2026-12-17', 'at': '10:00:00', 'devices': ['phone'], 'absent': [], 'tests': {'t': 'A test'},
         'of': {'phone': ['t']}, 'core': 'aaaaaaaaaaaa', 'jobs': {}, 'settings': [], 'options': {}},
        {'event': 'begins', 'at': '10:00:01', 'device': 'phone', 'test': 't', 'steps': 2, 'core': 'aaaaaaaaaaaa', 'modules': {'guards': '12345678'}},
        {'at': '10:00:02', 'device': 'phone', 'serial': 'emulator-5554', 'android': '17', 'screen': '1080 x 2400', 'app': '', 'test': 't', 'fix': 0,
         'step': 1, 'check': 'it opens', 'result': 'FAIL', 'why': 'it did not', 'picture': str(Path(out, 'phone', 't-01.png'))},
        {'event': 'core refused', 'at': '10:00:03', 'why': 'the driver as it is now can not run: SyntaxError', 'core': 'aaaaaaaaaaaa'},
        {'event': 'running', 'at': '10:00:03', 'why': '', 'set': 'bbbbbbbbbbbb', 'files': {}},
        {'event': 'running', 'at': '10:00:04', 'why': 'running/told.py, line 3: invalid syntax', 'set': 'bbbbbbbbbbbb', 'files': {}},
        {'event': 'moved', 'at': '10:00:04', 'device': 'phone', 'serial': '10.0.0.2:4000', 'was': '10.0.0.2:3999'},
        {'event': 'a kind not known yet', 'at': '10:00:05', 'device': 'phone'},
        {'event': 'ends', 'at': '10:00:06', 'device': 'phone', 'test': 't', 'result': 'did not pass', 'whole': {}},
        {'event': 'left', 'at': '10:00:06', 'device': 'phone', 'finished': True, 'why': ''},
        {'event': 'done', 'at': '10:00:07', 'result': 'FAILED'},
    ]
    Path(out, 'phone').mkdir(parents=True)
    Path(out, 'phone', 'log.txt').write_text('## A test\n10:00:01 1. it opens\n', encoding='utf8')
    Path(out, 'phone', 't-01.png').write_bytes(b'\x89PNG not really')
    Path(out, 'points.jsonl').write_text(''.join(json.dumps(x) + '\n' for x in lines), encoding='utf8')
    Path(out, 'todo.json').write_text('[]', encoding='utf8')


def the_view(out):
    """watch-out.py's screen on that folder, as the keys find it."""
    spec = importlib.util.spec_from_file_location('watch_out', HERE / 'watch-out.py')
    watch_out = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(watch_out)
    run = watch_out.Run(out)
    run.read()
    return watch_out, watch_out.View(run)


class Looks(unittest.TestCase):
    """Every look says what each colour becomes: one left out would show as plain text, as if it meant nothing."""

    def test_none_lacks_a_colour(self):
        out = Path(tempfile.mkdtemp(prefix='watch-out-'))
        self.addCleanup(shutil.rmtree, out, True)
        a_run(out)
        watch_out, _ = the_view(out)
        for name, look in watch_out.LOOKS.items():
            self.assertEqual([], [c for c, code in watch_out.COLOURS.items() if code not in look], name)


class Arrows(unittest.TestCase):
    """A pane that scrolls says so at the right end of its top and bottom line: solid where there is more."""

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='watch-out-'))
        self.addCleanup(shutil.rmtree, self.out, True)
        a_run(self.out)
        Path(self.out, 'phone', 'log.txt').write_text(''.join(f'10:00:01 {i}. a step\n' for i in range(50)), encoding='utf8')
        self.watch_out, self.view = the_view(self.out)

    def arrows(self, rows, wide, high):
        plain = [self.watch_out.ANSI.sub('', r) for r in rows]
        self.assertEqual([len(r) for r in plain], [wide] * high)
        return plain[0][-2] + plain[-1][-2]

    def log(self, back, high=12):
        self.view.log_back = back
        return self.arrows(self.view.box_log(60, high), 60, high)

    def test_the_log(self):
        self.assertEqual(self.log(0), '▲▽', 'at the newest')
        self.assertEqual(self.log(5), '▲▼', 'in the middle')
        self.assertEqual(self.log(999), '△▼', 'at the first')
        self.assertEqual(self.log(0, 80), '△▽', 'all of it fits')

    def test_the_tests(self):
        run = self.view.run
        run.tests = {f't{i}': '' for i in range(20)}
        tests = lambda high=10: self.arrows(self.view.box_tests(60, high), 60, high)
        self.assertEqual(tests(40), '△▽')
        self.view.within = 'tests'
        for at, arrows in ((0, '△▼'), (10, '▲▼'), (19, '▲▽')):
            self.view.test = at
            self.assertEqual(tests(), arrows)

    def test_the_checks(self):
        listed = self.view.listed()
        self.view.listed = lambda: listed[:1] * 30
        for back, arrows in ((0, '▲▽'), (15, '▲▼'), (29, '△▼')):
            self.view.back = back
            self.assertEqual(self.arrows(self.view.box_checks(90, 10), 90, 10), arrows)

    def test_one_that_does_not_scroll_has_none(self):
        self.assertEqual(self.arrows(self.view.box_check(60, 9), 60, 9), '──')


class Shown(unittest.TestCase):
    """What is shown is so (26 Dec: the tests being done again were hidden, and 73 of 74 was 100%)."""

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='watch-out-'))
        self.addCleanup(shutil.rmtree, self.out, True)
        a_run(self.out)
        self.watch_out, self.view = the_view(self.out)
        run = self.view.run
        run.result, run.tests, run.its = None, {f't{i}': '' for i in range(30)}, {}
        run.open, run.ends = {}, {(t, 'phone'): 'passed' for t in run.tests}

    def rows(self, box, *size): return [self.watch_out.ANSI.sub('', r) for r in getattr(self.view, box)(*size)]

    def test_what_is_done_again_is_not_hidden(self):
        run = self.view.run
        run.ends['t2', 'phone'], run.owed = 'running', {'phone': {'t2': 1, 't5': 1}}
        shown = '\n'.join(self.rows('box_tests', 60, 8))
        self.assertIn('t2 ', shown, 'being done now')
        self.assertIn('t5 ', shown, 'still to be done again')
        self.assertIn('30/30 passed', shown)

    def test_what_runs_stays_longest(self):
        run = self.view.run
        run.owed = {'phone': dict.fromkeys(run.tests, 1)}
        run.ends['t29', 'phone'] = 'running'
        self.assertIn('t29 ', '\n'.join(self.rows('box_tests', 60, 8)))

    def test_all_is_said_only_of_all(self):
        self.assertEqual([self.watch_out.percent(x) for x in (0, 73.9 / 74, .999999, sum([.1] * 10), 1)], ['0%', '99%', '99%', '100%', '100%'])

    def test_times(self):
        self.assertEqual([self.watch_out.clock(x) for x in (5, 65, 600, 3725)], ['5', '1:05', '10:00', '1:02:05'])
        self.assertEqual([self.watch_out.lasted(x) for x in (5, 65, 9284)], ['5 s', '1 min 5 s', '2 h 34 min'])

    def test_what_another_run_left_open(self):
        item = lambda test, **more: {'test': test, 'check': 'it opens', 'open': ['phone'], 'done': [], 'again': 0, 'owed': {}, 'step': 1, 'result': 'FAIL',
                                     'what': 'correct the app or the test', 'why': '', 'picture': None, **more}
        self.view.run.todo = [item('of-before'), item('t1'), item('t2', open=[], done=['phone'])]
        top, first, second, *_ = self.rows('box_todo', 110, 5)
        self.assertIn('(t1 1) → correct the app or the test', first, "this run's own comes first")
        self.assertIn('(of-before 1) → open since a run before; not in this one', second)
        self.assertIn('1/2 done', top)
        self.view.device = 1
        self.assertIn('not in this one', self.rows('box_todo', 110, 5)[2])


class WatchOut(unittest.TestCase):
    def test_it_writes_nothing(self):
        out = Path(tempfile.mkdtemp(prefix='watch-out-'))
        try:
            a_run(out)
            before, beside = state(out), state(HERE)
            env = {**os.environ, 'PYTHONDONTWRITEBYTECODE': ''}    # it must keep itself from writing them, not be kept
            env.pop('PYTHONDONTWRITEBYTECODE')
            done = subprocess.run([sys.executable, str(HERE / 'watch-out.py'), '--plain', '--once', '--out', str(out)], env=env,
                                  capture_output=True, text=True, encoding='utf8', errors='replace', timeout=60, cwd=str(out))
            self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
            self.assertIn('new driver code refused', done.stdout)
            self.assertIn('set bbbbbbbbbbbb from now on', done.stdout)
            self.assertIn('running/told.py, line 3', done.stdout)
            self.assertIn('found again under another name', done.stdout)
            self.assertNotIn('a kind not known yet', done.stdout, 'an unknown line is no check')
            self.assertEqual(state(out), before, 'the run it showed was changed')
            changed = {p for p, v in state(HERE).items() if beside.get(p) != v and not p.startswith(('out', 'selftest'))}
            self.assertEqual(changed, set(), 'it wrote beside itself')
        finally: shutil.rmtree(out, ignore_errors=True)


if __name__ == '__main__': unittest.main()
