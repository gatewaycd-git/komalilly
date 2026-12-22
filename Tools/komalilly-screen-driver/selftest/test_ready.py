# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Getting a device ready and putting the app on it (INVENTORY.md, section 5): the app put back on the driver's own
emulators only, an install that fails or waits for a question on the device said in plain words, a device too slow
to look at restarted once. The device and the install command are pretend. python -m unittest discover selftest"""
import contextlib
import io
import os
import time
import unittest
from pathlib import Path
from unittest import mock

from driver import health, inventory
from driver.droid import Stuck
from parts import device


class Install(unittest.TestCase):
    def setUp(self):
        p = mock.patch.dict(os.environ, {'SCREEN_DRIVER_INSTALL': 'install {serial}'})
        p.start()
        self.addCleanup(p.stop)
        self.said = []

    def install(self, done, asks=''):
        def within(command, secs, watching):
            self.command = command
            for _ in range(5): watching()    # an install that takes a while: it looks every 4 s
            return done
        clock = iter(range(0, 100, 5))
        with mock.patch.object(health, 'within', within), mock.patch.object(device, 'asking', return_value=asks), \
                mock.patch.object(time, 'monotonic', side_effect=lambda: next(clock)):
            device.install('adb-x (2)._adb-tls-connect._tcp', lambda: None, self.said.append)

    def test_the_serial_is_quoted_when_it_has_a_space(self):
        self.install((0, ''))
        self.assertEqual(self.command, 'install "adb-x (2)._adb-tls-connect._tcp"')

    def test_a_command_that_fails_says_what_it_said(self):
        with self.assertRaisesRegex(Stuck, 'could not be installed: no room'): self.install((1, 'no room\n'))

    def test_one_that_takes_over_200_s_is_too_slow(self):
        with self.assertRaisesRegex(Stuck, 'not installed after 200 s'): self.install(None)

    def test_a_question_on_the_device_is_said_once_and_named_when_nobody_answers(self):
        with self.assertRaisesRegex(Stuck, 'the device asked about it \\(PlayProtect\\), and in 200 s nobody answered'):
            self.install(None, asks='PlayProtect')
        self.assertEqual(len(self.said), 1)
        self.assertIn('answer it on the device', self.said[0])


class PutBack(unittest.TestCase):
    """The app missing on a device as a test begins (19 Dec)."""

    def setUp(self):
        self.device = mock.Mock(pkg='com.example.app')
        self.device.look.return_value = None
        self.its = mock.Mock(folder='.')
        self.its.app.return_value = self.device
        self.installs = []
        for p in (mock.patch.object(health, 'ready', return_value=None),
                  mock.patch.object(device, 'install', side_effect=lambda *a, **k: self.installs.append(a[0])),
                  mock.patch.dict(os.environ, {'SCREEN_DRIVER_INSTALL': 'install {serial}'}),
                  contextlib.redirect_stdout(io.StringIO())):
            p.__enter__()
            self.addCleanup(p.__exit__, None, None, None)

    def ready(self, own, there_after=True):
        answers = iter(['', 'package:/data/app.apk' if there_after else ''])
        # its traits are asked first since 21 Dec (parts/quirks.py): a device that says none has no quirk
        self.device.sh.side_effect = lambda c: '' if c.startswith(('getprop ', 'wm size')) else next(answers)
        with mock.patch.object(inventory, 'Devices') as devices:
            devices.return_value.in_group.return_value = own
            return device.get_ready(self.its, 'emulator-5554', Path('.'), None, {'restart': True, 'autopilot': False, 'install': False, 'app': None, 'stay': False})

    def test_on_the_drivers_own_emulator_it_is_put_back(self):
        self.assertIs(self.ready(own=True), self.device)
        self.assertEqual(self.installs, ['emulator-5554'])

    def test_on_somebody_elses_device_it_is_stuck_and_nothing_is_installed(self):
        with self.assertRaisesRegex(Stuck, 'is not installed on this device'): self.ready(own=False)
        self.assertEqual(self.installs, [])

    def test_still_missing_after_it_was_put_back_is_stuck(self):
        with self.assertRaisesRegex(Stuck, 'also after it was put on again'): self.ready(own=True, there_after=False)


if __name__ == '__main__': unittest.main()
