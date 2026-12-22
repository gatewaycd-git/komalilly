# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The frame (frame.py, FRAME-PLAN.md step 2): parts in the version versions.yaml names, every version kept, going
back by one line, a version that can't be used refused in plain words; and on pretend devices, a part changed in
the middle of a run taken at the next test (tests) or the next start of a device's process (device).
python -m unittest discover selftest"""
import contextlib
import io
import json
import os
import shutil
import tempfile
import time
import unittest
from pathlib import Path

import yaml

import frame
from driver.home import HOME
from selftest.pretend import setup


def fresh():
    """The frame as a new program has it."""
    frame._out, frame._seen = None, None
    frame._loaded.clear(); frame._using.clear(); frame.said.clear()


def changed_code(part, marker):
    """The part's code with one line more, which says marker when the part is loaded."""
    return (HOME / 'parts' / f'{part}.py').read_text(encoding='utf8') + f'\nMARKER = {marker!r}\n'


class Frame(unittest.TestCase):
    def setUp(self):
        fresh()
        self.out = Path(tempfile.mkdtemp(prefix='frame-'))
        self.addCleanup(fresh)

    def keep_changed(self, part, marker):
        root = Path(tempfile.mkdtemp(prefix='frame-root-'))
        (root / 'parts').mkdir()
        (root / 'parts' / f'{part}.py').write_text(changed_code(part, marker), encoding='utf8')
        return frame.keep(self.out, part, root)

    def name(self, **versions):
        frame.write(self.out, versions)
        os.utime(self.out / frame.VERSIONS, ns=(time.time_ns(), time.time_ns() + 1_000_000))    # another time than before, always

    def test_start_keeps_each_part_once_and_names_it(self):
        first = frame.start(self.out)
        self.assertEqual(set(first), set(frame.SWAPS))
        self.assertEqual(frame.start(self.out), first, 'the same code is the same version')
        for part, version in first.items():
            self.assertEqual((self.out / 'parts' / part / f'{version}.py').read_bytes(), (HOME / 'parts' / f'{part}.py').read_bytes())
        self.assertEqual(yaml.safe_load((self.out / 'versions.yaml').read_text(encoding='utf8'))['parts'], first)

    def test_without_a_run_or_a_name_the_runs_own_code(self):
        import parts.tests
        self.assertIs(frame.part('tests'), parts.tests)
        frame.use(self.out)
        self.assertIs(frame.part('tests'), parts.tests)

    def test_a_version_named_is_the_one_used_and_the_runs_own_stays(self):
        import parts.tests
        frame.start(self.out)
        new = self.keep_changed('tests', 'second')
        self.name(tests=new)
        self.assertEqual(frame.part('tests').MARKER, 'second')
        self.assertFalse(hasattr(parts.tests, 'MARKER'), "the run's own module is left as it is")
        self.assertEqual(frame.in_use()['tests'], new)

    def test_going_back_is_one_line(self):
        first = frame.start(self.out)
        new = self.keep_changed('tests', 'second')
        self.name(tests=new)
        self.assertEqual(frame.part('tests').MARKER, 'second')
        self.name(tests=first['tests'])
        self.assertFalse(hasattr(frame.part('tests'), 'MARKER'))
        self.assertEqual(frame.in_use()['tests'], first['tests'])

    def test_a_version_that_can_not_load_is_refused_once_and_the_one_in_use_goes_on(self):
        frame.start(self.out)
        good = self.keep_changed('tests', 'good')
        self.name(tests=good)
        frame.part('tests')
        broken = frame.id_of(b'def oops(:\n')
        (self.out / 'parts' / 'tests' / f'{broken}.py').write_bytes(b'def oops(:\n')
        self.name(tests=broken)
        said = io.StringIO()
        with contextlib.redirect_stdout(said):
            self.assertEqual(frame.part('tests').MARKER, 'good')
            self.assertEqual(frame.part('tests').MARKER, 'good')
        self.assertEqual(said.getvalue().count(f'the tests part {broken} can not be used (SyntaxError'), 1, said.getvalue())
        self.assertIn(f'version {good} goes on', said.getvalue())
        self.assertEqual(frame.in_use()['tests'], good)

    def test_a_file_that_is_not_what_its_name_says_is_refused(self):
        frame.start(self.out)
        new = self.keep_changed('tests', 'second')
        path = self.out / 'parts' / 'tests' / f'{new}.py'
        path.write_text(path.read_text(encoding='utf8') + '\nMARKER = "changed by hand"\n', encoding='utf8')
        self.name(tests=new)
        with contextlib.redirect_stdout(io.StringIO()) as said: module = frame.part('tests')
        self.assertFalse(hasattr(module, 'MARKER'))
        self.assertIn('is not what its name says', said.getvalue())

    def test_a_version_that_is_not_there_is_refused(self):
        frame.start(self.out)
        self.name(tests='0123456789ab')
        with contextlib.redirect_stdout(io.StringIO()) as said: frame.part('tests')
        self.assertIn('the tests part 0123456789ab can not be used (FileNotFoundError', said.getvalue())

    def test_a_versions_file_that_can_not_be_read_leaves_the_versions_in_use(self):
        frame.start(self.out)
        new = self.keep_changed('tests', 'second')
        self.name(tests=new)
        frame.part('tests')
        (self.out / 'versions.yaml').write_text('parts: [this, is, no, list of names]\n', encoding='utf8')
        os.utime(self.out / frame.VERSIONS, ns=(time.time_ns(), time.time_ns() + 2_000_000))
        with contextlib.redirect_stdout(io.StringIO()) as said: module = frame.part('tests')
        self.assertEqual(module.MARKER, 'second')
        self.assertIn('can not be read', said.getvalue())

    def test_a_part_that_can_not_change_during_a_run_is_the_runs_own(self):
        import parts.quirks
        frame.start(self.out)
        self.assertIs(frame.part('quirks'), parts.quirks)


def points(root): return [json.loads(x) for x in Path(root, 'out', 'points.jsonl').read_text(encoding='utf8').splitlines() if x.strip()]


def until(root, check, seconds=120):
    end = time.time() + seconds
    while time.time() < end:
        try:
            found = check(points(root))
            if found: return found
        except (OSError, ValueError): pass
        time.sleep(.3)
    raise AssertionError('it did not come to that in time')


@unittest.skipIf(os.environ.get('SELFTEST_QUICK'), 'whole runs: left out of the quick set')
class Runs(unittest.TestCase):
    """On pretend devices: a part changed in the middle of a run."""

    def setUp(self):
        self.root = setup.copy()
        self.addCleanup(shutil.rmtree, self.root, True)

    def change(self, part, marker):
        """A new version of the part kept in the run's folder, and named in its versions.yaml."""
        out = self.root / 'out'
        content = changed_code(part, marker).replace('    print(f"\\n## {t.test[\'name\']}")', f'    print(f"\\n## {{t.test[\'name\']}} ({marker})")')
        if part == 'tests': self.assertIn(f'({marker})', content, 'the line this test changes is not in parts/tests.py')
        version = frame.id_of(content.encode('utf8'))
        (out / 'parts' / part).mkdir(parents=True, exist_ok=True)
        (out / 'parts' / part / f'{version}.py').write_bytes(content.encode('utf8'))
        versions = yaml.safe_load((out / 'versions.yaml').read_text(encoding='utf8'))['parts']
        frame.write(out, {**versions, part: version})
        return version

    def test_a_new_tests_part_is_taken_at_the_next_test(self):
        run = setup.run_py(self.root, 'slow', 'short', '-d', 'fast', wait=False)
        first = until(self.root, lambda told: [p for p in told if p.get('event') == 'begins'])[0]['parts']['tests']
        new = self.change('tests', 'second version')
        run.wait(120)
        began = [p for p in points(self.root) if p.get('event') == 'begins']
        self.assertEqual([p['parts']['tests'] for p in began], [first, new])
        log = (self.root / 'out' / 'fast' / 'log.txt').read_text(encoding='utf8')
        self.assertIn('## short (second version)', log)
        record = json.loads((self.root / 'out' / 'manifest.json').read_text(encoding='utf8'))
        self.assertIn({'part': 'tests', 'from': first, 'to': new}, [{k: c[k] for k in ('part', 'from', 'to')} for c in record['devices']['fast']['changes'] if 'part' in c])
        self.assertEqual(points(self.root)[-1]['result'], 'PASSED')

    def test_a_new_device_part_is_taken_when_its_process_starts_again(self):
        run = setup.run_py(self.root, 'slow', 'flaky', 'short', 'slow', '-d', 'fast', wait=False)
        first = until(self.root, lambda told: [p for p in told if p.get('event') == 'begins'])[0]['parts']['device']
        new = self.change('device', 'second version')
        until(self.root, lambda told: [p for p in told if p.get('event') == 'ends' and p['test'] == 'flaky'])
        code, said = setup.run_py(self.root, '--fixed', 'flaky')
        self.assertEqual(code, 0, said)
        run.wait(120)
        began = [(p['test'], p['parts']['device']) for p in points(self.root) if p.get('event') == 'begins']
        self.assertEqual(began[0], ('slow', first))
        self.assertIn(('flaky', new), began[2:], began)

    def test_a_broken_tests_part_is_refused_and_the_run_goes_on(self):
        run = setup.run_py(self.root, 'slow', 'short', '-d', 'fast', wait=False)
        first = until(self.root, lambda told: [p for p in told if p.get('event') == 'begins'])[0]['parts']['tests']
        out = self.root / 'out'
        broken = frame.id_of(b'def oops(:\n')
        (out / 'parts' / 'tests' / f'{broken}.py').write_bytes(b'def oops(:\n')
        frame.write(out, {**yaml.safe_load((out / 'versions.yaml').read_text(encoding='utf8'))['parts'], 'tests': broken})
        run.wait(120)
        began = [p['parts']['tests'] for p in points(self.root) if p.get('event') == 'begins']
        self.assertEqual(began, [first, first])
        self.assertEqual(points(self.root)[-1]['result'], 'PASSED')
        self.assertIn(f'the tests part {broken} can not be used', (out / 'fast' / 'log.txt').read_text(encoding='utf8'))


if __name__ == '__main__': unittest.main()
