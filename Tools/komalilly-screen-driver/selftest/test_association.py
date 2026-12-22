# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The association of flags and actions (association.yaml, parts/association.py; FRAME-PLAN.md sections 3-5): the
real one is in order and accounts for every flag; what is wrong with one is found before anything is done; packages
nest, loops are refused with their chain, --explain shows the flat list, a package that fails stops the rest.
python -m unittest discover selftest"""
import argparse
import contextlib
import io
import tempfile
import textwrap
import unittest
from pathlib import Path

import gather_flags as gather
from parts import association
from parts.association import Association


def flags(*names):
    p = argparse.ArgumentParser()
    p.add_argument('tests', nargs='*')
    for name in names: p.add_argument(f'--{name}', action='store_true')
    return p


class Real(unittest.TestCase):
    def setUp(self):
        self.parser = gather.parser()
        self.it = Association(flags=association.defaults_of(self.parser))

    def test_the_real_one_is_in_order_and_accounts_for_every_flag(self):
        self.assertEqual(self.it.wrong, [])

    def test_every_action_package_is_called_by_some_command_line(self):
        self.assertEqual(self.it.unused(), [])

    def explained(self, *args):
        a = self.parser.parse_args([*args, '--explain'])
        return association.explain(self.it, a, association.defaults_of(self.parser)).splitlines()

    def test_explain_shows_what_today_s_command_lines_call(self):
        self.assertEqual(self.explained('--fixed'), ['prepare  (then goes on, unless it is done there)', 'fixed'])
        self.assertEqual(self.explained('--fixed', '--install', '--build'),
                         ['prepare  (then goes on, unless it is done there)', 'build  (then goes on, unless it is done there)', 'fixed'])
        self.assertEqual(self.explained('--pause', '--resume'), ['refused: --pause or --resume, not both'])
        self.assertEqual(self.explained('--resume'), ['pause  (then goes on, unless it is done there)', 'prepare  (then goes on, unless it is done there)',
                                                      'find-project  (then goes on, unless it is done there)', 'join  (then goes on, unless it is done there)', 'new-run'])
        self.assertEqual(self.explained('--report-json')[-1], 'reports')
        self.assertEqual(self.explained('reading', '--report-json')[-1], 'new-run')
        self.assertEqual(self.explained('--carry-on'), ['carry-on'])


class Made(unittest.TestCase):
    """Associations made up for the test, with packages of their own."""

    def setUp(self):
        self.folder = Path(tempfile.mkdtemp(prefix='association-'))
        (self.folder / 'actions').mkdir()

    def package(self, name, body):
        (self.folder / 'actions' / f'{name}.py').write_text(textwrap.dedent(body), encoding='utf8')

    def make(self, text, *names):
        (self.folder / 'association.yaml').write_text(textwrap.dedent(text), encoding='utf8')
        return Association(self.folder / 'association.yaml', flags=association.defaults_of(flags(*names)), actions=self.folder / 'actions')

    def test_a_flag_in_no_entry_and_no_value_is_said(self):
        self.package('fix', 'def do(a): pass\n')
        it = self.make('order:\n  - when: [fixed]\n    do: [fix]\nvalues: [tests]\n', 'fixed', 'quiet')
        self.assertEqual(it.wrong, [f'{self.folder / "association.yaml"}: the flag quiet is in no entry and not under "values": what it does is nowhere'])

    def test_a_flag_the_command_line_does_not_have_is_said(self):
        self.package('fix', 'def do(a): pass\n')
        it = self.make('order:\n  - when: [fixd]\n    do: [fix]\nvalues: [tests, fixed]\n', 'fixed')
        self.assertIn(f'{self.folder / "association.yaml"}: there is no flag fixd', it.wrong)

    def test_packages_nest_and_a_loop_is_refused_with_its_chain(self):
        for name in ('build', 'install', 'redo'): self.package(name, 'def do(a): pass\n')
        it = self.make('''
            packages:
              deploy: [build, install]
              refresh: [deploy, redo]
            order:
              - when: [fixed]
                do: [refresh]
            values: [tests]
        ''', 'fixed')
        self.assertEqual(it.wrong, [])
        self.assertEqual(it.flat(['refresh']), ['build', 'install', 'redo'])
        it = self.make('''
            packages:
              deploy: [build, refresh]
              refresh: [deploy, redo]
            order:
              - when: [fixed]
                do: [refresh]
            values: [tests]
        ''', 'fixed')
        self.assertIn('the packages loop: deploy -> refresh -> deploy', ' | '.join(it.wrong))

    def test_a_package_that_is_nowhere_is_said(self):
        it = self.make('order:\n  - when: [fixed]\n    do: [nothing-here]\nvalues: [tests]\n', 'fixed')
        self.assertIn('there is no package nothing-here: neither under "packages" nor actions/nothing_here.py', ' | '.join(it.wrong))

    def test_an_entry_that_refuses_and_does_is_said(self):
        self.package('fix', 'def do(a): pass\n')
        it = self.make('order:\n  - when: [fixed]\n    do: [fix]\n    refuse: no\n  - when: [fixed]\n    colour: red\n    do: [fix]\nvalues: [tests]\n', 'fixed')
        said = ' | '.join(it.wrong)
        self.assertIn('entry 1: it either refuses or does something, one of the two', said)
        self.assertIn('entry 2: "colour" means nothing here', said)

    def test_a_package_that_fails_stops_the_rest_and_nothing_is_done_when_it_is_not_in_order(self):
        self.package('build', 'def do(a): a.done.append("build"); raise SystemExit("the app was not built")\n')
        self.package('install', 'def do(a): a.done.append("install")\n')
        self.make('packages:\n  deploy: [build, install]\norder:\n  - when: [fixed]\n    do: [deploy]\nvalues: [tests]\n', 'fixed')
        p = flags('fixed')
        a = p.parse_args(['--fixed']); a.done = []
        with self.assertRaises(SystemExit) as said:
            association.run(a, p, self.folder / 'association.yaml', self.folder / 'actions')
        self.assertEqual((str(said.exception), a.done), ('the app was not built', ['build']))
        (self.folder / 'association.yaml').write_text('order:\n  - when: [fixed]\n    do: [install, missing]\nvalues: [tests]\n', encoding='utf8')
        a.done = []
        with self.assertRaises(SystemExit) as said:
            association.run(a, p, self.folder / 'association.yaml', self.folder / 'actions')
        self.assertIn('nothing was done: the association of flags and actions is not in order', str(said.exception))
        self.assertEqual(a.done, [])

    def test_go_on_and_done(self):
        self.package('first', 'def do(a): a.done.append("first")\n')
        self.package('stops', 'def do(a): a.done.append("stops"); return "done"\n')
        self.package('last', 'def do(a): a.done.append("last")\n')
        self.make('order:\n  - do: [first]\n    then: go on\n  - when: [fixed]\n    do: [stops]\n    then: go on\n  - do: [last]\nvalues: [tests, fixed]\n', 'fixed')
        p = flags('fixed')
        for args, done in (([], ['first', 'last']), (['--fixed'], ['first', 'stops'])):
            a = p.parse_args(args); a.done = []
            with contextlib.redirect_stdout(io.StringIO()): association.run(a, p, self.folder / 'association.yaml', self.folder / 'actions')
            self.assertEqual(a.done, done, args)


class OutsideTheCore(unittest.TestCase):
    """Owner, 21 Dec: the association, the action packages and gather-flags are not part of the core: read from the
    driver's own folder whichever core runs, each a version of its own, refused when it doesn't fit the core."""

    def test_none_of_them_is_in_a_core_snapshot(self):
        from driver import core
        from driver.home import HOME
        snapshot = core.files()
        for name in ('association.yaml', 'gather_flags.py', 'parts/flags.py'): self.assertNotIn(name, snapshot)
        self.assertFalse([n for n in snapshot if n.startswith('actions/')])
        self.assertEqual(association.FILE, HOME / 'association.yaml')
        self.assertIn('fixed', association.versions())

    def test_an_action_package_that_speaks_another_version_is_refused_and_nothing_is_done(self):
        folder = Path(tempfile.mkdtemp(prefix='association-'))
        (folder / 'actions').mkdir()
        (folder / 'actions' / 'fix.py').write_text("SPEAKS = {'actions': 2}\ndef do(a): a.done = True\n", encoding='utf8')
        (folder / 'association.yaml').write_text('order:\n  - do: [fix]\nvalues: [tests]\n', encoding='utf8')
        it = Association(folder / 'association.yaml', actions=folder / 'actions')
        self.assertEqual(it.wrong, [f"{folder / 'association.yaml'}: the action fix speaks other formats than this core (actions 2 against 1, its against the core's)"])

    def test_a_gather_flags_that_speaks_another_version_is_refused_in_plain_words(self):
        import sys
        from unittest import mock
        from driver import home
        folder = Path(tempfile.mkdtemp(prefix='outside-'))
        (folder / 'odd_flags.py').write_text("SPEAKS = {'flags': 2}\nraise SystemExit('it ran')\n", encoding='utf8')
        with mock.patch.object(home, 'HOME', folder), self.assertRaises(SystemExit) as said: home.outside('odd_flags')
        self.assertEqual(str(said.exception), f"{folder / 'odd_flags.py'} speaks other formats than this core (flags 2 against 1, its against the core's): nothing was done")
        self.assertNotIn('odd_flags', sys.modules)

    def test_the_actions_package_is_found_in_the_driver_s_folder_from_anywhere(self):
        import sys
        from driver.home import HOME
        sys.modules.pop('actions', None)
        found = association.package_of(HOME / 'actions')
        self.assertEqual([Path(p).resolve() for p in found.__path__], [(HOME / 'actions').resolve()])
        import importlib
        self.assertTrue(callable(importlib.import_module('actions.reports').write_reports))

    def test_an_actions_package_from_elsewhere_is_put_aside_for_the_driver_s_own(self):
        import sys
        import types
        from driver.home import HOME
        stray = types.ModuleType('actions'); stray.__path__ = [tempfile.mkdtemp(prefix='stray-actions-')]
        sys.modules['actions'] = stray; sys.modules['actions.reports'] = types.ModuleType('actions.reports')
        found = association.package_of(HOME / 'actions')
        self.assertIsNot(found, stray)
        self.assertEqual([Path(p).resolve() for p in found.__path__], [(HOME / 'actions').resolve()])
        self.assertNotIn('actions.reports', sys.modules)


if __name__ == '__main__': unittest.main()
