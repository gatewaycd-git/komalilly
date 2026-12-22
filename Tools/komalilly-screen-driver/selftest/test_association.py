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

from parts import association, flags as gather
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


if __name__ == '__main__': unittest.main()
