# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Instructions to a run that is going on (INVENTORY.md, section 2): the line a command writes, and what the run does
with each of its fields (take_fix). python -m unittest discover selftest"""
import argparse
import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from driver import inventory, project
from driver.lists import Job
from running.runner import take_fix
from running.told import fixes_in, tell_run
from running.worker import Worker


def worker(name, *tests, serial=None):
    w = Worker(serial or f'serial-{name}', name, [Job(file=f'{t}.yaml') for t in tests],
               {'recheck': 0, 'out': '.', 'project': '.'}, shared=None)
    w.start = mock.Mock()
    return w


def line(**fields):
    """An instruction as tell_run writes it, with these fields."""
    return {'tests': [], 'install': False, 'recheck': None, 'only_failed': False, 'add': [], 'next': False, 'devices': [], 'anew': {}, **fields}


class TakeFix(unittest.TestCase):
    def setUp(self):
        for patch in (mock.patch.object(project, 'Project'), mock.patch.object(inventory, 'allowed', return_value='')):
            patch.start()
            self.addCleanup(patch.stop)
        self.phone, self.tablet = worker('phone', 'a', 'b'), worker('tablet', 'a', 'b')
        self.workers = [self.phone, self.tablet]
        self.options = {'only_failed': False, 'absent': ['tcl'], 'recheck': 0, 'out': '.', 'project': '.'}
        self.todo = mock.Mock(items=[])
        self.told = []

    def take(self, fix, tell=True):
        take_fix(fix, self.workers, self.options, self.todo, fixes=1, tell=self.told.append if tell else None)

    def events(self, kind): return [p for p in self.told if p.get('event') == kind]

    def test_fixed_makes_each_device_owe_the_test_and_is_told(self):
        self.take(line(tests=['a']))
        self.assertEqual((self.phone.due, self.tablet.due), ({'a'}, {'a'}))
        self.assertEqual(self.events('fixed')[0]['tests'], ['a'])
        self.assertEqual(self.events('of')[-1]['of'], {'phone': ['a', 'b'], 'tablet': ['a', 'b']})

    def test_with_devices_only_those_do_it_again(self):
        for w in self.workers: w.result['tests'] = [{'name': 'a', 'passed': False, 'stopped': False}]
        self.take(line(tests=['a'], devices=['phone']))
        self.assertEqual((self.phone.due, self.tablet.due), ({'a'}, set()))
        for w in self.workers: w.counted()    # each left its process to read what was told
        self.assertEqual([[job.name for job in w.left_to_do()] for w in self.workers], [['a', 'b'], ['b']])
        self.assertEqual((self.phone.fixed, self.tablet.fixed), ({'a': 1}, {}))

    def test_one_that_passed_is_done_once_more_next_and_then_no_more(self):
        self.phone.result['tests'] = [{'name': 'a', 'passed': True, 'stopped': False}]
        self.take(line(anew={'phone': ['a']}))
        self.assertEqual([(p['device'], p['tests']) for p in self.events('owes')], [('phone', {'a': 1})])
        self.phone.counted()
        self.assertEqual([job.name for job in self.phone.left_to_do()], ['a', 'b'])
        self.phone.take({'event': 'ends', 'test': 'a', 'whole': {'name': 'a', 'passed': True, 'stopped': False}})
        self.assertEqual(([job.name for job in self.phone.left_to_do()], self.phone.owed), (['b'], {}))

    def test_one_it_is_in_as_that_is_told_is_done_once_more_after_it(self):
        self.phone.take({'event': 'begins', 'test': 'a'})
        self.take(line(anew={'phone': ['a']}))
        self.phone.take({'event': 'ends', 'test': 'a', 'whole': {'name': 'a', 'passed': True, 'stopped': False}})
        self.phone.counted()
        self.assertEqual([job.name for job in self.phone.left_to_do()], ['a', 'b'])

    def test_one_that_left_in_trouble_stays_away_when_only_others_are_meant(self):
        self.tablet.over, self.tablet.result['why'] = True, 'the emulator is gone'
        self.take(line(tests=['a'], devices=['phone']))
        self.assertEqual((len(self.phone.fixes), self.tablet.goes_on()), (1, False))
        self.take(line(tests=['a'], devices=['phone'], install=True))
        self.assertTrue(self.tablet.goes_on())    # a run has one app
        self.tablet.fixes = []
        self.take(line(devices=['tablet']))
        self.assertTrue(self.tablet.goes_on())

    def test_the_run_option_recheck_failed_holds_for_every_instruction(self):
        self.options['only_failed'] = True
        fix = line(tests=['a'], install=True)
        self.take(fix)
        self.assertTrue(fix['only_failed'])

    def test_install_makes_what_passed_owe_a_pass(self):
        self.phone.result['tests'] = [{'name': 'a', 'passed': True, 'stopped': False}]
        self.take(line(install=True))
        self.assertEqual(self.phone.owed, {'a': 1})
        self.assertEqual(self.events('owes')[0], {**self.events('owes')[0], 'device': 'phone', 'tests': {'a': 1}})

    def test_owes_is_told_only_when_it_changed(self):
        self.phone.result['tests'] = [{'name': 'a', 'passed': True, 'stopped': False}]
        self.take(line(install=True))
        self.take(line(install=True))
        self.assertEqual(len(self.events('owes')), 1)

    def test_pause_with_devices_pauses_only_those(self):
        self.take(line(pause=True, devices=['tablet']))
        self.assertEqual((self.phone.paused, self.tablet.paused), (False, True))
        self.assertEqual(self.events('paused')[0]['devices'], ['tablet'])

    def test_resume_without_devices_resumes_all(self):
        for w in self.workers: w.paused = True
        self.take(line(pause=False))
        self.assertFalse(any(w.paused for w in self.workers))

    def test_remove_with_devices_takes_out_only_there(self):
        self.take(line(remove=['b'], devices=['phone']))
        self.assertEqual(([j.name for j in self.phone.jobs], [j.name for j in self.tablet.jobs]), (['a'], ['a', 'b']))

    def test_add_reaches_only_the_devices_it_names(self):
        self.take(line(add=[{'file': 'c.yaml', 'values': {}, 'sideways': False, 'devices': ['tablet']}]))
        self.assertEqual(([j.name for j in self.phone.jobs], [j.name for j in self.tablet.jobs]), (['a', 'b'], ['a', 'b', 'c']))

    def test_a_device_that_joins_is_added_once_and_no_longer_absent(self):
        self.take(line(joins={'tcl': 'serial-tcl', 'phone': 'serial-phone'}))
        self.assertEqual([w.name for w in self.workers], ['phone', 'tablet', 'tcl'])
        self.assertTrue(self.workers[-1].over and self.workers[-1].through)
        self.assertEqual(self.options['absent'], [])
        self.assertEqual([p['device'] for p in self.events('joined')], ['tcl'])

    def test_after_resume_what_it_got_stuck_in_counts_anew(self):
        self.phone.alike = self.tablet.alike = ('a',)
        self.take(line(pause=True, devices=['phone'], itself=True))
        self.assertEqual((self.phone.alike, self.phone.paused_itself), (('a',), True))
        self.take(line(pause=False, devices=['phone']))
        self.assertEqual((self.phone.alike, self.phone.paused_itself, self.tablet.alike), ((), False, ('a',)))

    def test_a_device_that_joins_a_paused_run_is_paused_too(self):
        for w in self.workers: w.paused = True
        self.take(line(joins={'tcl': 'serial-tcl'}))
        self.assertTrue(self.workers[-1].paused)

    def test_read_back_in_a_new_core_nothing_is_told_and_the_fix_counts_once(self):
        self.take(line(tests=['a'], joins={'tcl': 'serial-tcl'}), tell=False)
        self.assertEqual(self.told, [])
        self.assertEqual(len(self.workers), 2)    # nobody joins on a read back
        self.assertEqual(self.phone.fixed, {'a': 1})
        self.assertEqual(self.phone.fixes, [])


class TheLine(unittest.TestCase):
    """What a command writes into out/fixed.jsonl: the format both sides must read the same way."""

    def test_a_line_has_every_field_with_its_default(self):
        out = Path(tempfile.mkdtemp(prefix='line-out-'))
        (out / 'points.jsonl').write_text(json.dumps({'event': 'started', 'options': {'project': '.', 'given': {}}}) + '\n', encoding='utf8')
        a = argparse.Namespace(out=str(out), install=False, recheck=None, recheck_failed=True, given={})
        with mock.patch.object(project, 'Project'), contextlib.redirect_stdout(io.StringIO()):
            took = tell_run(a, 'each device does again', [], {'tests': ['a']})
        self.assertFalse(took)    # no run is going on there: nobody took it, and that is said by the caller
        written = fixes_in(out)
        # since 21 Dec (step 4) a line says its format first: a run reading another one doesn't take it
        self.assertEqual(written, [{'format': 1, **line(tests=['a'], only_failed=True)}])


if __name__ == '__main__': unittest.main()
