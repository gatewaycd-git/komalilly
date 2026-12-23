# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/modules.py: hooks, ABOUT, and versions that wait for another module's steps. python -m unittest discover selftest"""
import shutil
import tempfile
import textwrap
import time
import types
import unittest
from pathlib import Path

from driver import modules, steps
from driver.droid import Stuck


class Device:
    """What the hooks are given: they write down what was done to it."""
    def __init__(self): self.done = []


class Modules(unittest.TestCase):
    def setUp(self):
        self.folder = Path(tempfile.mkdtemp(prefix='mods-')) / 'modules'
        self.folder.mkdir()
        self.steps_before = dict(steps.STEPS)
        for of in (modules.loaded, modules.broken, modules.stale, modules.ids, modules.seen, modules.own, modules.waiting, modules.joined):
            of.clear()
        modules.device = None

    def tearDown(self):
        modules.leave()
        steps.STEPS.clear(); steps.STEPS.update(self.steps_before)
        for of in (modules.loaded, modules.broken, modules.stale, modules.ids, modules.seen, modules.own, modules.waiting, modules.joined):
            of.clear()
        modules.device = None
        shutil.rmtree(self.folder.parent, ignore_errors=True)

    def write(self, name, text):
        path = self.folder / f'{name}.py'
        path.write_text(textwrap.dedent(text), encoding='utf8')
        time.sleep(.02)
        return path

    def load(self): return modules.load(self.folder)

    def test_joins_when_ready_and_leaves_at_the_end(self):
        self.write('mark', '''
            def joins(d): d.done.append('joins')
            def leaves(d): d.done.append('leaves')
        ''')
        self.load()
        d = Device()
        modules.join(d)
        modules.join(d)    # started again: joins once more, leaves once
        modules.leave()
        self.assertEqual(d.done, ['joins', 'joins', 'leaves'])

    def test_a_changed_module_puts_back_first_then_joins_anew(self):
        self.write('mark', '''
            def joins(d): d.done.append('joins 1')
            def leaves(d): d.done.append('leaves 1')
        ''')
        self.load()
        d = Device()
        modules.join(d)
        self.write('mark', '''
            def joins(d): d.done.append('joins 2')
            def leaves(d): d.done.append('leaves 2')
        ''')
        said = self.load()
        self.assertIn('was changed', ' '.join(said))
        modules.leave()
        self.assertEqual(d.done, ['joins 1', 'leaves 1', 'joins 2', 'leaves 2'])

    def test_a_module_taken_away_puts_back_what_it_did(self):
        path = self.write('mark', '''
            def joins(d): d.done.append('joins')
            def leaves(d): d.done.append('leaves')
        ''')
        self.load()
        d = Device()
        modules.join(d)
        path.unlink()
        self.assertIn('not there any more', ' '.join(self.load()))
        self.assertEqual(d.done, ['joins', 'leaves'])
        modules.leave()
        self.assertEqual(d.done, ['joins', 'leaves'], 'not twice')

    def test_a_broken_new_version_keeps_the_old_one_joined(self):
        self.write('mark', '''
            def joins(d): d.done.append('joins 1')
            def leaves(d): d.done.append('leaves 1')
        ''')
        self.load()
        d = Device()
        modules.join(d)
        self.write('mark', 'def joins(d:\n')
        self.assertIn('out of order', ' '.join(self.load()))
        modules.leave()
        self.assertEqual(d.done, ['joins 1', 'leaves 1'])

    def test_stuck_in_a_hook_goes_to_the_caller_and_the_module_stays(self):
        self.write('guard', '''
            from driver.kit import Stuck, step
            def joins(d): raise Stuck('the battery is at 4%')
            @step('guarded thing')
            def guarded(d, value): return True, ''
        ''')
        self.load()
        with self.assertRaises(Stuck) as said: modules.join(Device())
        self.assertIn('battery', str(said.exception))
        self.assertIn('guarded thing', steps.STEPS)
        self.assertTrue(hasattr(modules.loaded[self.folder / 'guard.py'], 'joins'), 'a Stuck is no fault of the module')

    def test_a_stop_from_the_run_in_a_hook_is_not_the_module_going_wrong(self):
        # 20 Dec: a core swap or --fast stops a device while a module's hook is talking to it; its hooks stay on
        self.write('careful', '''
            import sys
            Halted = sys.modules['driver.droid'].Halted
            def before(d): raise Halted()
            def after(d): d.done.append('after')
        ''')
        self.load()
        from driver.droid import Halted
        with self.assertRaises(Halted): modules.around('before', Device())
        d = Device()
        modules.around('after', d)
        self.assertEqual(d.done, ['after'])
        self.assertTrue(hasattr(modules.loaded[self.folder / 'careful.py'], 'before'))

    def test_any_other_error_in_a_hook_leaves_its_hooks_out_and_keeps_its_steps(self):
        self.write('sloppy', '''
            from driver.kit import step
            def before(d): raise KeyError('oops')
            def after(d): d.done.append('after')
            @step('sloppy step')
            def sloppy(d, value): return True, ''
        ''')
        self.load()
        d = Device()
        modules.around('before', d)
        modules.around('after', d)
        self.assertEqual(d.done, [], 'none of its hooks after one went wrong')
        self.assertIn('sloppy step', steps.STEPS)

    def test_before_run_is_given_the_run(self):
        self.write('look', '''
            from driver.kit import Stuck
            def before_run(run):
                if 'test server' in run.needs: raise Stuck('the test server does not answer')
        ''')
        self.load()
        modules.before_run(types.SimpleNamespace(needs=set()))
        with self.assertRaises(Stuck): modules.before_run(types.SimpleNamespace(needs={'test server'}))

    def test_about_for_another_kit_is_out_of_order(self):
        self.write('old', '''
            ABOUT = {'kit': 99}
        ''')
        self.load()
        self.assertIn("kit's version 99", modules.broken[self.folder / 'old.py'])

    def test_about_hooks_must_be_what_it_has(self):
        self.write('says', '''
            ABOUT = {'kit': 1, 'hooks': ['joins', 'leaves']}
            def joins(d): pass
        ''')
        self.load()
        self.assertIn("ABOUT says its hooks are ['joins', 'leaves'], and it has ['joins']", modules.broken[self.folder / 'says.py'])

    def test_a_version_waits_for_steps_that_come_later_in_the_same_look(self):
        # "a_user" comes before "b_maker" in the folder: it waits, and is taken once b_maker is there
        self.write('a_user', '''
            from driver.kit import do, step
            ABOUT = {'kit': 1, 'uses': ['make thing']}
            @step('use thing')
            def use(d, value): return do(d, 'make thing')
        ''')
        self.write('b_maker', '''
            from driver.kit import step
            @step('make thing')
            def make(d, value): return True, 'made'
        ''')
        said = self.load()
        self.assertIn('use thing', steps.STEPS, said)
        self.assertEqual(modules.waiting, {})

    def test_a_changed_version_waits_and_the_old_one_stays_until_its_steps_come(self):
        self.write('a_user', '''
            from driver.kit import step
            @step('use thing')
            def use(d, value): return True, 'old'
        ''')
        self.load()
        self.write('a_user', '''
            from driver.kit import do, step
            ABOUT = {'kit': 1, 'uses': ['make new thing']}
            @step('use thing')
            def use(d, value): return do(d, 'make new thing')
        ''')
        said = ' '.join(self.load())
        self.assertIn('waits for make new thing', said)
        self.assertEqual(steps.STEPS['use thing'](None, None), (True, 'old'), 'the old version stays in use')
        self.assertEqual(self.load(), [], 'said once, not at every look')
        self.write('b_maker', '''
            from driver.kit import step
            @step('make new thing')
            def make(d, value): return True, 'new'
        ''')
        said = ' '.join(self.load())
        self.assertIn('with what it waited for', said)
        self.assertEqual(steps.STEPS['use thing'](None, None), (True, 'new'))

    def test_a_new_module_that_waits_says_why_its_steps_are_not_there(self):
        self.write('a_user', '''
            from driver.kit import step
            ABOUT = {'kit': 1, 'uses': ['never made']}
            @step('use thing')
            def use(d, value): return True, ''
        ''')
        self.load()
        self.assertNotIn('use thing', steps.STEPS)
        self.assertIn('which waits', modules.why_not('use thing'))


if __name__ == '__main__': unittest.main()
