# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Commands to a device: one that fails isn't the same as one that got no answer, or never left this computer."""
import subprocess
import types
import unittest
from unittest import mock

from driver import droid
from driver.droid import Dev, Over
from driver.steps import shell


def device(said):
    def stop(why, *_): raise AssertionError(why)
    return types.SimpleNamespace(sh=mock.Mock(return_value=said), stop=stop)


class Shell(unittest.TestCase):
    def test_what_it_printed_is_given_back(self):
        self.assertEqual(shell(device('one=1\ntwo\n=0\n'), 'cat file'), 'one=1\ntwo')

    def test_a_command_that_failed_says_how(self):
        with self.assertRaisesRegex(AssertionError, r'^the command failed \(1\): mkdir: exists$'):
            shell(device('mkdir: exists\n=1\n'), 'mkdir a')

    def test_no_answer_is_a_device_too_slow_to_tell(self):
        for said in ('', '\n', 'half of what it was going to s', 'a=b, and then nothing'):
            with self.assertRaisesRegex(Over, 'too slow to tell', msg=said): shell(device(said), 'mkdir a')


class Adb(unittest.TestCase):
    """23 Dec: seven devices began at once, and three commands were lost while the adb they share didn't answer."""
    BUSY = subprocess.CompletedProcess([], 1, b'', b'* daemon not running; starting now\nadb.exe: cannot connect to daemon\n')

    def setUp(self):
        self.d = Dev.__new__(Dev)
        self.d.serial, self.d.halt, self.d.alive = 'emulator-5554', None, lambda: None
        self.sleep = self.put('time.sleep')
        self.run_ = self.put('subprocess.run')

    def put(self, what):
        p = mock.patch.object(getattr(droid, what.split('.')[0]), what.split('.')[1])
        self.addCleanup(p.stop)
        return p.start()

    def test_what_never_left_this_computer_is_sent_again(self):
        self.run_.side_effect = [self.BUSY, self.BUSY, subprocess.CompletedProcess([], 0, b'=0\n', b'')]
        self.assertEqual(self.d.adb('shell', 'mkdir a'), '=0\n')
        self.assertEqual(self.run_.call_count, 3)

    def test_not_for_ever(self):
        self.run_.return_value = self.BUSY
        with self.assertRaisesRegex(Over, 'too slow to tell: adb on this computer does not answer'): self.d.adb('shell', 'mkdir a')
        self.assertEqual(self.run_.call_count, 5)

    def test_a_command_that_did_leave_is_sent_once(self):
        self.run_.return_value = subprocess.CompletedProcess([], 1, b'', b'adb.exe: device offline\n')
        self.assertEqual(self.d.adb('shell', 'mkdir a'), '')
        self.assertEqual(self.run_.call_count, 1)


if __name__ == '__main__': unittest.main()
