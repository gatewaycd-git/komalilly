# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""gather-flags (gather_flags.py, FRAME-PLAN.md section 3a): flags from the command line, configs and a test; the
command line wins, then the test, then the configs, a later one over an earlier one, each override said; a flag on
the command line nobody knows stops everything with the nearest one known, one in YAML is said and left out; configs
name configs, loops refused. python -m unittest discover selftest"""
import contextlib
import io
import json
import os
import sys
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

from driver import home
from driver.lists import Lists
import gather_flags as flags
from selftest.pretend import setup
from selftest.test_pretend import events, points, until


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

    def test_explain_says_what_each_flag_comes_to_and_where_it_is_from(self):
        from parts import association
        folder = project(**{'lists/base.yaml': 'options: {autopilot: true, recheck: 1}\n', 'lists/more.yaml': 'options: {recheck: 2, odd: 1}\nwith: [base]\n',
                            'tests/b.yaml': 'name: b\nflags: {stay: true}\nsteps:\n  - slow: 1\n'})
        a = gathered('b', '--with', 'more', '--project', str(folder), '--no-restart', '--explain')
        before = dict(vars(a))
        said = association.flags_from(a)
        for line in ('--restart False: the command line', '--recheck 2: lists/more.yaml', '--autopilot True: lists/base.yaml', '--stay True: the test b, for itself',
                     'lists/more.yaml gives --odd, which this driver does not take from a config: left out'): self.assertIn(line, said)
        self.assertEqual(vars(a), before, 'explaining changes nothing')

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


class Renewed(unittest.TestCase):
    """driver.home.renewed(): a package outside the core as its file is now, the version before when that can't be used."""

    def setUp(self):
        self.folder = Path(tempfile.mkdtemp(prefix='renewed-'))
        before = home.HOME
        home.HOME = self.folder
        def put_back():
            home.HOME = before
            sys.modules.pop('some_flags', None)
            for of in (home._versions, home._refused): of.pop('some_flags', None)
        self.addCleanup(put_back)

    def write(self, text): (self.folder / 'some_flags.py').write_text(text, encoding='utf8')

    def test_a_change_is_taken_and_said_once_also_within_the_same_second(self):
        self.write("WHAT = 'one'\n")
        found, said = home.renewed('some_flags')
        self.assertEqual((found.WHAT, said), ('one', ''), 'the first is no news')
        self.write("WHAT = 'two'\n")
        found, said = home.renewed('some_flags')
        self.assertEqual(found.WHAT, 'two')
        self.assertIn('some_flags.py was changed: version ', said)
        self.assertEqual(home.renewed('some_flags'), (found, ''))

    def test_what_can_not_be_used_leaves_the_version_before_and_is_said_once(self):
        self.write("WHAT = 'one'\n")
        first, _ = home.renewed('some_flags')
        for text, why in (('def oops(:\n', 'SyntaxError'), ("raise ValueError('oops')\n", 'ValueError: oops'), ("raise SystemExit('bye')\n", 'bye'),
                          ("SPEAKS = {'flags': 2}\n", 'speaks other formats than this core'), (None, 'FileNotFoundError')):
            with self.subTest(text):
                if text is None: (self.folder / 'some_flags.py').unlink()
                else: self.write(text)
                found, said = home.renewed('some_flags')
                self.assertIs(found, first)
                self.assertIs(sys.modules['some_flags'], first)
                self.assertIn('the version before, ', said)
                self.assertIn(why, said)
                self.assertNotIn('nothing was done', said)
                self.assertEqual(home.renewed('some_flags'), (first, ''))

    def test_a_slip_in_the_driver_s_own_code_is_not_laid_on_it(self):
        import frame
        self.write("WHAT = 'one'\n")
        with mock.patch.object(frame, 'formats', side_effect=SyntaxError('parts/tests.py, line 57')), self.assertRaises(SystemExit) as said: home.renewed('some_flags')
        self.assertIn("the driver's own code can not be read, so some_flags.py was not used: SyntaxError: parts/tests.py, line 57", str(said.exception))

    def test_with_none_before_it_is_refused(self):
        self.write('def oops(:\n')
        with self.assertRaises(SystemExit) as said: home.renewed('some_flags')
        self.assertIn('can not be used: SyntaxError', str(said.exception))
        self.assertNotIn('some_flags', sys.modules)


@unittest.skipIf(os.environ.get('SELFTEST_QUICK'), 'whole runs: left out of the quick set')
class Runs(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()
        lists = self.root / 'projects' / 'pretend' / 'lists'
        lists.mkdir(exist_ok=True)
        (lists / 'loud.yaml').write_text('options: {verbose: true, colour: red}\n', encoding='utf8')

    def flagged(self, name):
        (self.root / 'projects' / 'pretend' / 'tests' / f'{name}.yaml').write_text(f'name: {name}\nflags: {{stay: true}}\nsteps:\n  - slow: 2\n', encoding='utf8')

    def test_gather_flags_changed_during_a_run_counts_from_the_next_test_on(self):
        for name in ('one', 'two', 'three'): self.flagged(name)
        run = setup.run_py(self.root, 'one', 'two', 'three', '-d', 'fast', wait=False)
        file = self.root / 'gather_flags.py'
        text = file.read_text(encoding='utf8')
        until(self.root, lambda told: len(events(told, 'begins')) == 1)
        file.write_text(text + '\n# a change\n', encoding='utf8')
        until(self.root, lambda told: len(events(told, 'begins')) == 2)
        time.sleep(.5)    # begins is told before the test's flags are read: the next change is for the third
        file.write_text('def oops(:\n', encoding='utf8')
        run.wait(120)
        told = points(self.root)
        said = [p['why'] for p in events(told, 'module')]
        self.assertEqual(len(said), 2, said)
        self.assertRegex(said[0], '^gather_flags.py was changed: version [0-9a-f]{12} from now on$')
        self.assertIn('gather_flags.py was changed, and the version before, ', said[1])
        self.assertEqual((told[-1]['result'], [p['result'] for p in events(told, 'ends')]), ('PASSED', ['passed'] * 3))

    def test_a_broken_gather_flags_with_none_before_makes_only_tests_with_flags_stuck(self):
        self.flagged('flagged')
        run = setup.run_py(self.root, 'slow', 'flagged', 'short', '-d', 'fast', wait=False)
        until(self.root, lambda told: events(told, 'begins'))    # nothing read it yet in the device's process
        (self.root / 'gather_flags.py').write_text('def oops(:\n', encoding='utf8')
        run.wait(120)
        told = points(self.root)
        self.assertEqual([(p['test'], p['result']) for p in events(told, 'ends')], [('slow', 'passed'), ('flagged', 'did not pass'), ('short', 'passed')])
        stuck = [p['why'] for p in told if p.get('result') == 'STUCK' and 'check' in p]
        self.assertEqual(len(stuck), 1)
        self.assertIn("the test's own flags can not be read", stuck[0])
        self.assertEqual(events(told, 'again'), [], 'the device was not started again for it')

    def test_a_config_given_with_with_counts_and_what_it_gives_wrong_is_said(self):
        code, said = setup.run_py(self.root, 'slow', '-d', 'fast', '--with', 'loud')
        self.assertEqual(code, 0, said)
        self.assertIn('PASS [fast', said)    # --verbose, from the config
        self.assertIn('lists/loud.yaml gives --colour, which this driver does not take from a config: left out', said)
        first = json.loads(Path(self.root, 'out', 'points.jsonl').read_text(encoding='utf8').splitlines()[0])
        self.assertEqual((first['options']['verbose'], first['options']['cli']), (True, ['configs', 'device', 'tests']))


if __name__ == '__main__': unittest.main()
