# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The line to a server (modules/around.py), and adb ending in the middle of a test. adb's server ends for every device
when one calls on a way that was just taken away (20 and 23 Dec): the way changes before what is open on it is closed.
python -m unittest discover selftest"""
import importlib.util
import types
import unittest
from unittest import mock

from driver.ear import Ear
from driver.home import HOME
from parts import device


def around():
    spec = importlib.util.spec_from_file_location('around_for_test', HOME / 'modules' / 'around.py')
    it = importlib.util.module_from_spec(spec)
    with mock.patch('driver.kit.step', lambda *a, **k: lambda f: f): spec.loader.exec_module(it)
    return it


class Lines(unittest.TestCase):
    def setUp(self):
        self.did = []
        self.d = types.SimpleNamespace(lines={}, at_end={}, adb=lambda *a: self.did.append(' '.join(a)), reach=lambda to: self.did.append(f'way to {to}'))
        self.around = around()
        real, did = self.around.Line.set, self.did
        def noted(line, state, speed=None): did.append(f'line {state}'); real(line, state, speed)
        self.around.Line.set = noted

    def test_the_way_goes_before_what_is_open_on_it_is_cut(self):
        self.around.line(self.d, 'cut', '127.0.0.1:25601')
        self.assertEqual(self.did, ['reverse --remove tcp:25601', 'line cut'])

    def test_at_the_end_the_new_way_is_there_before_the_old_one_ends(self):
        self.around.line(self.d, 'slow', '127.0.0.1:25601', 60)
        self.did.clear()
        self.d.at_end['line 25601']()
        self.assertEqual(self.did, ['way to 127.0.0.1:25601', 'line cut'])
        self.assertEqual(self.d.lines, {})

    def test_the_other_states_count_before_the_way_leads_there(self):
        self.around.line(self.d, 'silent', '127.0.0.1:25601')
        self.assertEqual(self.did, ['line silent', 'way to 127.0.0.1:25601'])
        self.d.at_end['line 25601']()


class AdbEnds(unittest.TestCase):
    def ear(self, *ends):
        """An ear whose log ends in these ways, one after the other."""
        with mock.patch('threading.Thread'): it = Ear('emulator-5554', 'app')
        class Over(Exception): pass
        with mock.patch.object(it, 'connect', side_effect=[*ends, Over()]), mock.patch('driver.ear.time.sleep'), mock.patch('builtins.print'), self.assertRaises(Over): it.listen()
        return it

    def trouble(self, ear):
        d = types.SimpleNamespace(ear=ear, serial='emulator-5554', lost=lambda: '')
        with mock.patch.object(device.health, 'answers', return_value=True): return device.trouble_of(d, {'checks': [{'why': ''}]})

    def test_a_test_in_which_adb_ended_says_nothing_of_the_app(self):
        ear = self.ear(ConnectionResetError(10054, 'closed by the remote host'))
        self.assertIn('adb itself ended', self.trouble(ear))
        ear.clear()
        self.assertIsNone(self.trouble(ear), 'the next test is another matter')

    def test_a_log_that_only_could_not_be_opened_is_no_such_thing(self):
        self.assertIsNone(self.trouble(self.ear(ConnectionError('adb said device offline'), ConnectionRefusedError())))


if __name__ == '__main__': unittest.main()
