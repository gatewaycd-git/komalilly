# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What the run writes down of the rarer things (points.jsonl, INVENTORY.md section 7): a phone under another name, a
step slower than usual, a device that asks for somebody, a test left out on a device, new code that was refused.
python -m unittest discover selftest"""
import contextlib
import io
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from driver import disk
from running.runner import Run
from selftest.test_order import names, worker


class Writes(unittest.TestCase):
    def setUp(self):
        self.w = worker('a', 'b')
        self.w.pipe = mock.Mock()
        self.told = []
        run = self.run_ = object.__new__(Run)
        run.out, run.workers, run.said, run.swap, run.flight = Path(tempfile.mkdtemp(prefix='writes-')), [self.w], set(), None, None
        run.todo, run.past = mock.Mock(), mock.Mock()
        run.past.take.return_value = []
        run.see_trials, run.tell, run.options = mock.Mock(), self.told.append, {'verbose': False}

    def came(self, event, **more):
        self.w.pipe.recv.return_value = {'event': event, 'at': '10:00:00', 'device': 'phone', **more}
        with contextlib.redirect_stdout(io.StringIO()) as said: self.run_.came(self.w)
        return said.getvalue()

    def kinds(self): return [p['event'] for p in self.told]

    def test_a_phone_under_another_name_is_that_one_from_then_on(self):
        said = self.came('moved', serial='10.0.0.2:4000', was='emulator-5554')
        self.assertEqual((self.w.serial, self.w.result['serial']), ('10.0.0.2:4000', '10.0.0.2:4000'))
        self.assertEqual(self.told, [{'event': 'moved', 'at': '10:00:00', 'device': 'phone', 'serial': '10.0.0.2:4000', 'was': 'emulator-5554'}])
        self.assertIn('phone answers as 10.0.0.2:4000 now', said)

    def test_a_step_slower_than_usual_is_written_before_what_told_it(self):
        self.run_.past.take.return_value = ['a, step 2 took 40 s, mostly 5']
        said = self.came('begins', test='a')
        self.assertEqual(self.told[0], {'event': 'slow', 'at': '10:00:00', 'device': 'phone', 'why': 'a, step 2 took 40 s, mostly 5'})
        self.assertEqual(self.kinds(), ['slow', 'begins'])
        self.assertIn('took 40 s', said)

    def test_a_device_that_asks_for_somebody_is_said_at_once(self):
        said = self.came('asks', why='confirm the install on the phone')
        self.assertEqual((self.kinds(), said.strip()), (['asks'], 'phone: confirm the install on the phone'))

    def test_a_test_left_out_on_a_device_is_taken_out_of_its_work(self):
        self.came('skips', test='a')
        self.assertEqual(names(self.w.jobs), ['b'])
        self.assertEqual(self.told, [{'event': 'of', 'at': '10:00:00', 'of': {'phone': ['b']}}], 'who does what, so that the reports leave it out')

    def test_new_code_that_was_refused_is_written_once(self):
        run = self.run_
        run.taking, run.refusals, run.fixes, run.starting = False, 0, 0, {}
        self.w.over = True
        run.end = lambda: 0
        (run.out / 'core').mkdir()
        disk.append_json(run.out / 'core' / 'refused.jsonl', {'at': '10:00:01', 'why': 'SyntaxError in kit.py'})
        with contextlib.redirect_stdout(io.StringIO()): run.turn(); run.turn()
        self.assertEqual([(p['event'], p['why']) for p in self.told], [('core refused', 'SyntaxError in kit.py')])


if __name__ == '__main__': unittest.main()
