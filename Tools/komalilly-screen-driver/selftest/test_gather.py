# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""gather-flags (gather_flags.py, FRAME-PLAN.md section 3a): flags from the command line, configs and a test; the
command line wins, then the test, then the configs, a later one over an earlier one, each override said; a flag on
the command line nobody knows stops everything with the nearest one known, one in YAML is said and left out; configs
name configs, loops refused. python -m unittest discover selftest"""
import contextlib
import io
import json
import os
import tempfile
import unittest
from pathlib import Path

from driver.lists import Lists
import gather_flags as flags
from selftest.pretend import setup


def gathered(*args):
    with contextlib.redirect_stdout(io.StringIO()): return flags.gather(list(args))[0]


def project(**files):
    folder = Path(tempfile.mkdtemp(prefix='gather-'))
    files.setdefault('tests/a.yaml', 'name: a\nsteps:\n  - slow: 1\n')
    for name, text in files.items():
        (folder / name).parent.mkdir(parents=True, exist_ok=True)
        (folder / name).write_text(text, encoding='utf8')
    return folder


class CommandLine(unittest.TestCase):
    def test_a_flag_nobody_knows_stops_everything_with_the_nearest_one(self):
        said = io.StringIO()
        with contextlib.redirect_stderr(said), self.assertRaises(SystemExit) as code: flags.gather(['--fixd'])
        self.assertEqual(code.exception.code, 2)
        self.assertIn('unrecognized arguments: --fixd', said.getvalue())
        self.assertIn('--fixd: no such flag; did you mean --fixed?', said.getvalue())

    def test_what_was_given_on_it_is_known(self):
        a = gathered('reading', '--stay', '--app', 'x.y', '--no-restart')
        self.assertEqual(a.cli, ['app', 'restart', 'stay', 'tests'])
        self.assertEqual(gathered().cli, [])


class Configs(unittest.TestCase):
    def test_a_later_one_over_an_earlier_and_the_command_line_over_all(self):
        a = gathered('--app', 'typed.app')
        said = flags.apply(a, [('lists/base.yaml', {'fast': True, 'app': 'base.app', 'stay': True}), ('lists/emulators.yaml', {'stay': False})])
        self.assertEqual((a.app, a.fast, a.stay), ('typed.app', True, False))
        self.assertIn("lists/emulators.yaml gives --stay False, over lists/base.yaml: True", said)
        self.assertIn("the command line's --app counts, not lists/base.yaml: 'base.app'", said)

    def test_what_a_config_gives_that_this_driver_does_not_take_is_said_and_left_out(self):
        a = gathered()
        said = flags.apply(a, [('lists/odd.yaml', {'quick': True, 'recheck': 'twice', 'autopilot': True})])
        self.assertTrue(a.autopilot)
        self.assertEqual(a.recheck, None)
        self.assertIn('lists/odd.yaml gives --quick, which this driver does not take from a config: left out', said)
        self.assertIn("lists/odd.yaml: --recheck: 'twice' is not a int: left out", said)

    def test_the_same_as_before_for_today_s_lists(self):
        # what a list's options did before 21 Dec: the command line's --no-restart stays, a list's restart: false counts
        a = gathered('--no-restart')
        flags.apply(a, [('lists/x.yaml', {'restart': True, 'autopilot': True})])
        self.assertEqual((a.restart, a.autopilot), (False, True))
        a = gathered()
        flags.apply(a, [('lists/x.yaml', {'restart': False})])
        self.assertFalse(a.restart)

    def test_with_takes_flags_and_devices_and_configs_name_configs(self):
        folder = project(**{'lists/base.yaml': 'options: {autopilot: true, stay: true}\ndevices: [phone]\n',
                            'lists/emulators.yaml': 'with: [base]\noptions: {stay: false}\n',
                            'lists/quick.yaml': 'tests: [a]\noptions: {fast: true}\n'})
        found = Lists(folder).configs(['emulators', 'quick'])
        self.assertEqual(found.wrong, [])
        self.assertEqual([w for w, _ in found.sources], ['lists/base.yaml', 'lists/emulators.yaml', 'lists/quick.yaml'])
        self.assertEqual((found.devices, found.jobs), (['phone'], []), 'their tests are not run')

    def test_a_loop_of_configs_is_refused_with_its_chain(self):
        folder = project(**{'lists/one.yaml': 'with: [two]\noptions: {fast: true}\n', 'lists/two.yaml': 'with: [one]\noptions: {stay: true}\n'})
        self.assertIn('the configs loop: one -> two -> one', Lists(folder).configs(['one']).wrong)

    def test_a_test_is_no_config(self):
        folder = project()
        self.assertIn('it is a test, not a config', ' | '.join(Lists(folder).configs(['a']).wrong))

    def test_a_file_of_options_named_as_a_test_runs_nothing_and_gives_its_flags(self):
        folder = project(**{'lists/loud.yaml': 'options: {verbose: true}\n'})
        found = Lists(folder).add(['loud', 'a'])
        self.assertEqual(([j.name for j in found.jobs], found.sources[0][1]), (['a'], {'verbose': True}))


class Tests(unittest.TestCase):
    def test_a_test_counts_over_a_config_and_under_the_command_line(self):
        test = {'flags': {'stay': True, 'sideways': True, 'colour': 'red'}}
        own, said = flags.of_test(test, cli=['sideways'])
        self.assertEqual(own, {'stay': True})
        self.assertIn("the command line's --sideways counts, not the test's True", said)
        self.assertIn('the test gives --colour, which this driver does not take from a test: left out', said)

    def test_flags_that_are_no_list_of_flags_are_said(self):
        self.assertEqual(flags.of_test({'flags': ['stay']}, []), ({}, ['the test\'s flags are written as "stay: true": left out']))
        self.assertEqual(flags.of_test({'name': 'x'}, []), ({}, []))


@unittest.skipIf(os.environ.get('SELFTEST_QUICK'), 'whole runs: left out of the quick set')
class Runs(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()
        lists = self.root / 'projects' / 'pretend' / 'lists'
        lists.mkdir(exist_ok=True)
        (lists / 'loud.yaml').write_text('options: {verbose: true, colour: red}\n', encoding='utf8')

    def test_a_config_given_with_with_counts_and_what_it_gives_wrong_is_said(self):
        code, said = setup.run_py(self.root, 'slow', '-d', 'fast', '--with', 'loud')
        self.assertEqual(code, 0, said)
        self.assertIn('PASS [fast', said)    # --verbose, from the config
        self.assertIn('lists/loud.yaml gives --colour, which this driver does not take from a config: left out', said)
        first = json.loads(Path(self.root, 'out', 'points.jsonl').read_text(encoding='utf8').splitlines()[0])
        self.assertEqual((first['options']['verbose'], first['options']['cli']), (True, ['configs', 'device', 'tests']))


if __name__ == '__main__': unittest.main()
