# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Lists of tests and what a device may not do (INVENTORY.md, section 10): lists in lists, their options, devices and
values, and what is wrong with them; bans from devices.yaml and from the environment, which keep a test off a device
from the start. python -m unittest discover selftest"""
import json
import re
import tempfile
import unittest
from pathlib import Path

from driver.lists import Lists
from selftest.pretend import setup


def project(**files):
    """A project folder with these tests and lists, {'tests/a.yaml': text}."""
    folder = Path(tempfile.mkdtemp(prefix='lists-'))
    for name in ('a', 'b', 'c'): files.setdefault(f'tests/{name}.yaml', f'name: {name}\nsteps:\n  - slow: 1\n')
    for name, text in files.items():
        (folder / name).parent.mkdir(parents=True, exist_ok=True)
        (folder / name).write_text(text, encoding='utf8')
    return folder


def lists(folder, *asked): return Lists(folder).add(list(asked))


class Files(unittest.TestCase):
    def test_a_test_by_name_and_all(self):
        folder = project()
        self.assertEqual([j.name for j in lists(folder, 'b').jobs], ['b'])
        self.assertEqual([j.name for j in lists(folder, 'all').jobs], ['a', 'b', 'c'])

    def test_a_name_nobody_knows_is_said(self):
        self.assertIn('there is no test or list called "zz"', lists(project(), 'zz').wrong[0])

    def test_a_list_in_a_list_with_values_and_sideways(self):
        folder = project(**{'lists/inner.yaml': 'tests:\n  - a: {values: {MODE: Paged}}\n',
                            'lists/outer.yaml': 'tests:\n  - inner\n  - b: {sideways: true}\n  - c\ndevices: [phone]\noptions: {autopilot: true}\n'})
        found = lists(folder, 'outer')
        self.assertEqual([j.name for j in found.jobs], ['a (Paged)', 'b (sideways)', 'c'])
        self.assertEqual((found.devices, found.options), (['phone'], {'autopilot': True}))

    def test_only_the_outer_lists_devices_and_options_count(self):
        folder = project(**{'lists/inner.yaml': 'tests: [a]\ndevices: [tablet]\noptions: {fast: true}\n',
                            'lists/outer.yaml': 'tests: [inner]\n'})
        found = lists(folder, 'outer')
        self.assertEqual((found.devices, found.options), ([], {}))

    def test_a_test_in_two_lists_runs_once(self):
        folder = project(**{'lists/one.yaml': 'tests: [a, b]\n', 'lists/two.yaml': 'tests: [b, c]\n'})
        self.assertEqual([j.name for j in lists(folder, 'one', 'two').jobs], ['a', 'b', 'c'])

    def test_a_list_that_has_itself_in_it_is_refused(self):
        folder = project(**{'lists/loop.yaml': 'tests: [loop]\n'})
        self.assertTrue(any('this list has itself in it' in w for w in lists(folder, 'loop').wrong))

    def test_what_means_nothing_in_a_list_is_said(self):
        folder = project(**{'lists/odd.yaml': 'tests: [a]\ncolour: red\noptions: {quick: true}\n'})
        wrong = ' | '.join(lists(folder, 'odd').wrong)
        self.assertIn('"colour" means nothing in a list', wrong)
        # an option nobody knows no longer stops the run (owner, 21 Dec): gather_flags.py says it and leaves it out
        self.assertNotIn('quick', wrong)
        self.assertEqual(lists(folder, 'odd').sources[0][1], {'quick': True})


class Bans(unittest.TestCase):
    """On the pretend devices: a banned test is left out on that device from the start, and said."""

    def setUp(self):
        self.root = setup.copy()

    def started(self):
        first = json.loads(Path(self.root, 'out', 'points.jsonl').read_text(encoding='utf8').splitlines()[0])
        return first['of']

    def test_never_in_devices_yaml_keeps_a_test_off_that_device(self):
        (self.root / 'devices.yaml').write_text('devices:\n  fast: {serial: fast, never: [hang]}\n  slow: {serial: slow}\n', encoding='utf8')
        code, said = setup.run_py(self.root, 'slow', 'hang', '-d', 'fast')
        self.assertIn('fast leaves out hang: "hang" must never run there', said)
        self.assertEqual(self.started(), {'fast': ['slow']})

    def test_a_ban_in_the_environment_comes_on_top(self):
        code, said = setup.run_py(self.root, 'slow', 'flaky', '-d', 'fast', more={'SCREEN_DRIVER_NEVER': 'fast=flaky'})
        self.assertIn('fast leaves out flaky: "flaky" must never run there', said)
        self.assertEqual(self.started(), {'fast': ['slow']})

    def test_a_banned_step_bans_every_test_with_it(self):
        # hang has a slow step too: both are left out, and nothing is left to run
        code, said = setup.run_py(self.root, 'slow', 'hang', '-d', 'fast', more={'SCREEN_DRIVER_NEVER': 'fast=slow'})
        self.assertIn('fast leaves out slow, hang: "slow" must never run there', said)
        self.assertIn('none of these can run on these devices', said)
        self.assertFalse(Path(self.root, 'out', 'points.jsonl').exists())


class Written(unittest.TestCase):
    def test_every_test_of_komalilly_is_in_its_lists_for_people(self):
        # 26 Dec: 39 of 81 were not in the README, and 19 not in COVERAGE.md; nobody had noticed
        its = Path(__file__).parent.parent / 'projects' / 'komalilly'
        names = {p.stem for p in (its / 'tests').glob('*.yaml')}
        for file in ('README.md', 'COVERAGE.md'):
            there = set(re.findall(r'`([\w-]+)`', (its / file).read_text(encoding='utf8')))
            self.assertEqual(sorted(names - there), [], f'missing in {file}')


if __name__ == '__main__': unittest.main()
