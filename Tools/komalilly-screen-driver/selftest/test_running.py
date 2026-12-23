# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The run's own packages (running/): outside the core, taken as one set, and changed in the middle of a run between
two of its turns (frame.py go, renew, take, put_back). python -m unittest discover selftest"""
import json
import os
import tempfile
import types
import unittest
from pathlib import Path
from unittest import mock

import yaml

import frame
from driver import core, home
from selftest.pretend import setup
from selftest.test_pretend import QUICK, done, events, points, until


def folder(root, **files):
    place = Path(tempfile.mkdtemp(prefix='running-')) if root is None else root
    for name, text in files.items(): (place / f'{name}.py').write_text(text, encoding='utf8')
    return place


class Outside(unittest.TestCase):
    def test_they_are_in_no_snapshot_of_the_core(self):
        self.assertEqual([name for name in core.files() if name.startswith('running')], [])
        self.assertIn('running', core.OUTSIDE_FOLDERS)

    def test_ones_that_do_not_fit_the_core_or_each_other_are_said_by_name(self):
        for files, said in (({'a': "SPEAKS = {'points': 7}\n"}, 'running/a.py speaks points 7, the core speaks points 1'),
                            ({'a': "SPEAKS = {'told': 1}\n", 'b': "SPEAKS = {'told': 2}\n"}, 'running/b.py speaks told 2, running/a.py speaks told 1'),
                            ({'a': 'x = 1\ndef oops(:\n'}, 'running/a.py, line 2: '), ({}, "there are none of the run's own packages")):
            with self.subTest(said), self.assertRaises(ValueError) as e: home.formats(folder(None, **files))
            self.assertIn(said, str(e.exception))

    def test_the_copy_of_a_set_that_does_not_load_is_refused_and_leaves_nothing(self):
        its, out = folder(None, a="SPEAKS = {'run': 1}\nraise KeyError('at once')\n"), Path(tempfile.mkdtemp(prefix='running-out-'))
        with mock.patch.object(core, 'HOME', its.parent), mock.patch.object(home, 'RUNNING', its.name), self.assertRaises(core.CoreError) as e:
            core.running_snapshot(out)
        self.assertIn('as they are now can not be used', str(e.exception))
        self.assertEqual([p for p in out.rglob('*') if p.is_file()], [])


class Go(unittest.TestCase):
    """frame.go with a made-up run, and sets that a test hands it."""

    def setUp(self):
        self.addCleanup(home.put_running, home.use_running())    # what the other self-tests hold stays the same
        env = mock.patch.dict(os.environ)
        env.start(); self.addCleanup(env.stop)
        self.out = Path(tempfile.mkdtemp(prefix='running-out-'))
        self.told = []

    def set_of(self, does):
        """A set whose Run does this at each turn."""
        return folder(None, runner=f"SPEAKS = {{'run': 1}}\nclass Run:\n    def turn(self):\n        {does}\n    def made_of(self): return [self]\n")

    def run_in(self, place):
        home.use_running(place); os.environ[home.PLACE] = str(place)
        from running.runner import Run
        run = Run()
        run.out, run.turns, run.tell = self.out, 0, self.told.append
        return run

    def go(self, run, *sets):
        """Turns it, and gives it these sets, one after each turn."""
        sets = list(sets)
        with mock.patch.object(frame, 'renew', lambda run: frame.take(run, sets.pop(0)) if sets else None), mock.patch('builtins.print'): return frame.go(run)

    def test_the_run_goes_on_with_all_it_knows_in_the_new_code(self):
        new = self.set_of('self.turns += 1; return f"ended by the new one after {self.turns}" if self.turns > 2 else None')
        run = self.run_in(self.set_of('self.turns += 1'))
        self.assertEqual(self.go(run, new), 'ended by the new one after 3')
        self.assertEqual(os.environ[home.PLACE], str(new), 'the programs it starts from then on use it too')
        self.assertEqual(yaml.safe_load((self.out / 'versions.yaml').read_text(encoding='utf8'))['running'], new.name)

    def test_ones_that_break_in_use_give_way_to_those_before(self):
        old = self.set_of('self.turns += 1; return "ended by the old one" if self.turns > 1 else None')
        self.assertEqual(self.go(self.run_in(old), self.set_of('raise KeyError("oops")')), 'ended by the old one')
        self.assertIn("broke in use (KeyError: 'oops'): the run goes on with those before", self.told[-1]['why'])
        self.assertEqual((os.environ[home.PLACE], self.told[-1]['event']), (str(old), 'running'))

    def test_without_ones_before_a_mistake_ends_the_run_as_ever(self):
        with self.assertRaises(KeyError): self.go(self.run_in(self.set_of('raise KeyError("oops")')))

    def test_ones_that_can_not_be_taken_change_nothing(self):
        run = self.run_in(self.set_of('self.turns += 1; return "ended by the old one" if self.turns > 1 else None'))
        self.assertEqual(self.go(run, folder(None, runner="SPEAKS = {'run': 1}\n")), 'ended by the old one')
        self.assertIn('could not be taken (AttributeError', self.told[-1]['why'])

    def test_an_instruction_a_new_version_broke_at_is_taken_once_more(self):
        from running import runner
        run = types.SimpleNamespace(taking=True, fixes=4, out=self.out, workers=[], swap=None, starting={}, refusals=0, end=lambda: 'over', up={})
        with mock.patch.object(runner, 'fixes_in', return_value=[]): self.assertEqual(runner.Run.turn(run), 'over')
        self.assertEqual((run.fixes, run.taking), (3, False))


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()
        for n in range(1, 6): (self.root / 'projects' / 'pretend' / 'tests' / f't{n}.yaml').write_text(f'name: t{n}\nsteps:\n  - slow: 3\n', encoding='utf8')
        self.names = [f't{n}' for n in range(1, 6)]
        self.run_now = setup.run_py(self.root, *self.names, '-d', 'fast', 'hang', wait=False)
        self.addCleanup(self.run_now.kill)
        self.first = until(self.root, lambda told: len(events(told, 'begins')) == 2)[0]['running']['set']

    def change(self, name, was, becomes):
        path = self.root / 'running' / f'{name}.py'
        # as it was, to the byte: Git gives the files Windows line endings in a new folder, and other endings are a change
        before, text = path.read_bytes(), path.read_text(encoding='utf8')
        self.assertEqual(text.count(was), 1, f'{name} is not as this test changes it')
        path.write_text(text.replace(was, becomes), encoding='utf8', newline='\n')
        return before

    def over(self, tests=None):
        code = self.run_now.wait(120)
        told, said = points(self.root), (self.root / 'run.txt').read_text(encoding='utf8')
        self.assertEqual((code, done(said)[0]), (0, 'PASSED'), said)
        self.assertEqual(sorted((p['device'], p['test']) for p in events(told, 'ends')), sorted((d, t) for d in ('fast', 'hang') for t in tests or self.names), 'each once')
        return told, said

    def test_a_changed_one_is_taken_in_the_middle_and_nothing_is_done_twice(self):
        self.change('worker', "        if point.get('event') == 'ends': self.at = None\n", "        if point.get('event') == 'ends': self.at = None; print(f'{self.name}: the new worker')\n")
        told = until(self.root, lambda told: events(told, 'running'))
        new = events(told, 'running')[0]
        self.assertEqual((new['why'], new['set'] != self.first), ('', True))
        code, said = setup.run_py(self.root, '--add', 'short')    # commands and the run still understand each other
        self.assertEqual(code, 0, said)
        told, said = self.over([*self.names, 'short'])
        self.assertIn('fast: the new worker', said)
        self.assertIn('hang: the new worker', said)
        self.assertEqual(events(told, 'carried on'), [], 'no device had to stop for it')
        record = json.loads((self.root / 'out' / 'manifest.json').read_text(encoding='utf8'))
        self.assertEqual([x['set'] for x in record['running']], [self.first, new['set']])
        self.assertNotEqual(record['running'][0]['files']['worker'], record['running'][1]['files']['worker'])

    def test_one_that_can_not_be_used_is_said_once_and_the_run_goes_on(self):
        good = self.change('told', 'def put_off(out):\n', 'def put_off(out:\n')
        told = until(self.root, lambda told: events(told, 'running'))
        self.assertIn('running/told.py, line', events(told, 'running')[0]['why'])
        self.assertEqual(events(told, 'running')[0]['set'], self.first)
        code, said = setup.run_py(self.root, '--add', 'short')
        self.assertIn("nothing was done: the run's own packages can not be used: running/told.py, line", said)
        self.assertNotIn('Traceback', said)
        (self.root / 'running' / 'told.py').write_bytes(good)
        told, said = self.over()
        self.assertEqual(len(events(told, 'running')), 1, 'put right as it was: nothing new')

    def test_other_formats_wait_for_the_next_run(self):
        for name in ('told', 'runner'): self.change(name, "SPEAKS = {'told': 1", "SPEAKS = {'told': 2")
        until(self.root, lambda told: any('told 2 against 1' in p['why'] for p in events(told, 'running')))
        told, said = self.over()
        self.assertEqual({p['set'] for p in events(told, 'running')}, {self.first})

    def test_one_that_breaks_in_use_gives_way_and_no_instruction_is_lost(self):
        self.change('runner', "    now = time.strftime('%H:%M:%S')\n    fix['only_failed']", "    raise KeyError('a broken take_fix')\n    fix['only_failed']")
        until(self.root, lambda told: events(told, 'running'))
        code, said = setup.run_py(self.root, '--add', 'short')
        self.assertEqual(code, 0, said)
        told, said = self.over([*self.names, 'short'])
        self.assertIn("broke in use (KeyError: 'a broken take_fix')", events(told, 'running')[-1]['why'])
        self.assertEqual((events(told, 'running')[-1]['set'], len(events(told, 'fixed'))), (self.first, 1))

    def test_with_a_new_core_the_run_takes_them_as_they_are_then(self):
        with open(self.root / 'driver' / 'kit.py', 'a', encoding='utf8') as kit: kit.write('\n# another core\n')
        self.change('worker', 'QUIET = 6    #', 'QUIET = 7    #')
        code, said = setup.run_py(self.root, '--core')
        self.assertEqual(code, 0, said)
        told, said = self.over()
        self.assertEqual(len(events(told, 'carried on')), 1)
        self.assertNotEqual(events(told, 'carried on')[0]['running']['set'], self.first)


if __name__ == '__main__': unittest.main()
