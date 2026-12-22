# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The to-do list (INVENTORY.md, section 7): what it says to do, when the driver deals with trouble itself (20 Dec),
its boxes, and what a new run takes over from it. python -m unittest discover selftest"""
import tempfile
import unittest

from running import remedies
from running.remedies import ToDo


def check(result='FAIL', why='it did not', device='phone', serial='emulator-5554', test='reading', name='the page opens'):
    return {'test': test, 'check': name, 'result': result, 'why': why, 'device': device, 'serial': serial, 'step': 3, 'picture': ''}


class Remedy(unittest.TestCase):
    def test_on_an_emulator_the_driver_says_it_deals_with_slowness_itself(self):
        said = remedies.remedy(check('STUCK', 'the device was too slow to tell: no answer'), {})
        self.assertTrue(said.startswith('nothing to do yet: the driver restarts the emulator itself'))

    def test_once_it_tried_it_is_for_people(self):
        said = remedies.remedy(check('STUCK', 'the device was too slow to tell'), {}, tried_again=True)
        self.assertEqual(said, 'restart the device or close what keeps it busy')

    def test_on_a_real_device_it_is_for_people_at_once(self):
        said = remedies.remedy(check('STUCK', 'the device was too slow to tell', serial='987800398E12444'), {})
        self.assertEqual(said, 'restart the device or close what keeps it busy')

    def test_the_projects_own_advice_comes_before_the_drivers(self):
        said = remedies.remedy(check(why='HTTP Error 404 at /api'), {'HTTP Error 404': 'update the server'})
        self.assertEqual(said, 'update the server')

    def test_what_nobody_knows(self):
        self.assertEqual(remedies.remedy(check('STUCK', 'something new'), {}), 'get past this step')
        self.assertEqual(remedies.remedy(check(why='x', name='the app did not crash'), {}), 'find the crash')
        self.assertEqual(remedies.remedy(check(why='x'), {}), 'correct the app or the test')


class List(unittest.TestCase):
    def setUp(self):
        self.out = tempfile.mkdtemp(prefix='todo-out-')

    def test_the_driver_deals_with_it_once_per_device_then_says_it_tried(self):
        todo = ToDo(self.out, {})
        slow = check('STUCK', 'the device was too slow to tell')
        todo.take(slow)
        self.assertTrue(todo.items[0]['what'].startswith('nothing to do yet'))
        todo.take(slow)
        self.assertEqual(todo.items[0]['what'], 'the driver restarted it and tried again already; restart the device or close what keeps it busy')

    def test_a_failure_is_ticked_off_on_the_device_it_passes_on(self):
        todo = ToDo(self.out, {})
        todo.take(check())
        todo.take(check(device='tablet', serial='emulator-5556'))
        todo.take(check('PASS', '', device='phone'))
        self.assertEqual((todo.items[0]['open'], todo.items[0]['done']), (['tablet'], ['phone']))
        self.assertEqual(remedies.line(todo.items[0]), '[✗] tablet: the page opens (reading 3) → correct the app or the test')

    def test_one_box_per_pass_it_needs(self):
        todo = ToDo(self.out, {}, again=1)
        todo.take(check())
        self.assertEqual([b for b, _ in remedies.boxes(todo.items[0])], ['[✗]', '[ ]'])
        todo.take(check('PASS', ''))
        self.assertEqual([b for b, _ in remedies.boxes(todo.items[0])], ['[✓]', '[ ]'])
        self.assertEqual(remedies.words(todo.items[0]), 'phone: the page opens (reading 3) → passes, will be checked again')
        todo.owe('phone', {})
        self.assertEqual([b for b, _ in remedies.boxes(todo.items[0])], ['[✓]', '[✓]'])
        self.assertEqual(remedies.words(todo.items[0]), 'phone: the page opens (reading 3) → done')

    def test_a_told_fix_waits_to_be_done_again(self):
        todo = ToDo(self.out, {})
        todo.take(check())
        todo.fixed(['reading'], [])
        self.assertEqual(remedies.state(todo.items[0]), 'next')
        self.assertIn('fixed, waits to be done again', remedies.line(todo.items[0]))

    def test_a_new_run_takes_over_only_what_is_open_with_its_own_recheck(self):
        todo = ToDo(self.out, {})
        todo.take(check(test='reading'))
        todo.take(check(test='paging'))
        todo.take(check('PASS', '', test='paging'))
        then = ToDo(self.out, {}, again=0)
        self.assertEqual([x['test'] for x in then.items], ['reading'])
        self.assertEqual((then.items[0]['again'], then.items[0]['done']), (0, []))
        self.assertEqual(len(remedies.boxes(then.items[0])), 1)    # a second round asks no more than the run's --recheck

    def test_a_run_in_a_new_core_takes_the_list_as_it_was(self):
        todo = ToDo(self.out, {})
        todo.take(check(test='reading'))
        todo.take(check('PASS', '', test='reading'))
        self.assertEqual(len(ToDo(self.out, {}, carried=True).items), 1)


if __name__ == '__main__': unittest.main()
