# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""watch-out.py only looks: after it showed a run, every file is as it was, and no new one is there; also beside it.
python -m unittest discover selftest"""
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
