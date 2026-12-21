# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Whether a device answers, and what the driver does when it doesn't (INVENTORY.md, section 5): the 60 s grace, a
restart of an emulator with its own command, a phone on Wi-Fi found again under another name, and never a restart of
a person's device without --autopilot. adb and the clock are pretend here. python -m unittest discover selftest"""
import contextlib
import io
import json
import types
import unittest
from unittest import mock

from driver import health
from driver.droid import Stuck


class Clock:
    """time.time and time.sleep that take no time."""
    def __init__(self): self.now = 1000.0
    def time(self): return self.now
    def sleep(self, secs): self.now += secs


class Pretend(unittest.TestCase):
    def setUp(self):
        self.clock = Clock()
        self.patch(health, 'time', self.clock)
        self.alive = mock.Mock()

    def patch(self, where, name, value=None, **kw):
        p = mock.patch.object(where, name, value, **kw) if value is not None else mock.patch.object(where, name, **kw)
        thing = p.start()
        self.addCleanup(p.stop)
        return thing

    def quietly(self, f, *args, **kw):
        with contextlib.redirect_stdout(io.StringIO()): return f(*args, **kw)


class Names(unittest.TestCase):
    def test_a_phone_on_wifi_is_the_same_phone_under_another_name(self):
        self.assertEqual(health.phone_of('adb-ZT4-x (2)._adb-tls-connect._tcp'), 'adb-ZT4-x._adb-tls-connect._tcp')
        self.assertEqual(health.phone_of('192.168.1.20:41234'), '192.168.1.20')

    def test_this_computer_keeps_its_port(self):
        self.assertEqual(health.phone_of('127.0.0.1:5555'), '127.0.0.1:5555')

    def test_what_is_wireless(self):
        self.assertTrue(health.wireless('adb-ZT4-x._adb-tls-connect._tcp'))
        self.assertTrue(health.wireless('192.168.1.20:41234'))
        self.assertFalse(health.wireless('emulator-5554'))
        self.assertFalse(health.wireless('987800398E12444'))


class Ready(Pretend):
    def setUp(self):
        super().setUp()
        self.ask = self.patch(health, 'ask')
        self.remember = self.patch(health, 'remember')
        self.restart = self.patch(health, 'restart')
        self.restart_real = self.patch(health, 'restart_real')
        self.found_again = self.patch(health, 'found_again', return_value='')

    def answering(self, after=None):
        """It answers, or only once this many seconds have gone by."""
        began = self.clock.now
        self.patch(health, 'answers', side_effect=lambda serial: after is not None and self.clock.now - began >= after)

    def test_a_device_that_answers_is_left_as_it_is(self):
        self.answering(after=0)
        self.assertIsNone(self.quietly(health.ready, 'emulator-5554', self.alive))
        self.remember.assert_called_once()
        self.restart.assert_not_called()

    def test_one_that_comes_back_within_60_s_is_not_restarted(self):
        self.answering(after=50)
        self.assertIsNone(self.quietly(health.ready, 'emulator-5554', self.alive))
        self.ask.assert_any_call('emulator-5554', 'reconnect')
        self.restart.assert_not_called()

    def test_an_emulator_silent_for_60_s_is_restarted(self):
        self.answering()
        self.assertTrue(self.quietly(health.ready, 'emulator-5554', self.alive, command_in='e.json'))
        self.restart.assert_called_once_with('emulator-5554', self.alive, 'e.json')
        self.assertGreaterEqual(self.clock.now - 1000, 60)

    def test_with_no_restart_an_emulator_is_stuck(self):
        self.answering()
        with self.assertRaisesRegex(Stuck, 'may not be restarted'): self.quietly(health.ready, 'emulator-5554', self.alive, may_restart=False)
        self.restart.assert_not_called()

    def test_a_persons_device_is_never_restarted_without_autopilot(self):
        self.answering()
        with self.assertRaisesRegex(Stuck, 'unlock it and check its cable'): self.quietly(health.ready, '987800398E12444', self.alive)
        self.restart_real.assert_not_called()

    def test_with_autopilot_a_persons_device_is_restarted(self):
        self.answering()
        self.quietly(health.ready, '987800398E12444', self.alive, autopilot=True)
        self.restart_real.assert_called_once()

    def test_a_phone_on_wifi_under_another_name_is_found_after_10_s(self):
        self.answering()
        self.found_again.return_value = 'adb-x (2)._adb-tls-connect._tcp'
        with self.assertRaises(health.Moved) as moved: self.quietly(health.ready, 'adb-x._adb-tls-connect._tcp', self.alive)
        self.assertEqual(moved.exception.serial, 'adb-x (2)._adb-tls-connect._tcp')
        self.assertLess(self.clock.now - 1000, 60)

    def test_it_says_it_is_alive_while_it_waits(self):
        self.answering()
        self.quietly(health.ready, 'emulator-5554', self.alive)
        self.assertGreater(self.alive.call_count, 20)


class Restart(Pretend):
    def setUp(self):
        super().setUp()
        self.popen = self.patch(health.subprocess, 'Popen')
        self.end = self.patch(health, 'end')
        self.patch(health, 'wait_for', return_value=True)

    def test_a_gone_emulator_with_no_known_command_is_stuck_saying_what_to_do(self):
        self.patch(health, 'processes', return_value=[])
        with self.assertRaisesRegex(Stuck, 'start it, then say --fixed'): self.quietly(health.restart, 'emulator-5554', self.alive, None)

    def test_a_gone_emulator_is_started_with_its_remembered_command_and_no_snapshot(self):
        self.patch(health, 'processes', return_value=[])
        self.patch(health, 'remembered', return_value=['emulator', '-avd', 'phone'])
        said = io.StringIO()
        with contextlib.redirect_stdout(said): health.restart('emulator-5554', self.alive, 'e.json')
        self.assertEqual(self.popen.call_args[0][0], ['emulator', '-avd', 'phone', '-no-snapshot-load'])
        self.assertIn('its program had ended', said.getvalue())

    def test_a_running_one_is_ended_first_and_its_own_snapshot_choice_kept(self):
        mine = [(11, ['emulator', '-avd', 'phone', '-snapshot', 'clean', '-port', '5554'])]
        self.patch(health, 'processes', side_effect=[mine, []])
        self.quietly(health.restart, 'emulator-5554', self.alive)
        self.end.assert_called_once_with(11)
        self.assertEqual(self.popen.call_args[0][0], mine[0][1])

    def test_one_that_does_not_come_up_is_stuck(self):
        self.patch(health, 'processes', return_value=[])
        self.patch(health, 'remembered', return_value=['emulator'])
        self.patch(health, 'wait_for', return_value=False)
        with self.assertRaisesRegex(Stuck, 'does not come up'): self.quietly(health.restart, 'emulator-5554', self.alive, 'e.json')

    def test_a_phone_on_wifi_is_not_restarted(self):
        with self.assertRaisesRegex(Stuck, 'connect it again'): health.restart_real('192.168.1.20:41234', self.alive)


class Processes(Pretend):
    """Which programs are this emulator's (Windows' list, as PowerShell gives it)."""

    def listed(self, *commands):
        said = json.dumps([{'ProcessId': n, 'CommandLine': c} for n, c in enumerate(commands, 1)])
        self.patch(health.subprocess, 'run', return_value=types.SimpleNamespace(stdout=said))
        self.patch(health.os, 'name', 'nt')

    def test_by_its_port(self):
        self.listed('emulator.exe -avd phone -port 5554', 'emulator.exe -avd tablet -port 5556')
        self.assertEqual(health.processes('emulator-5556'), [(2, ['emulator.exe', '-avd', 'tablet', '-port', '5556'])])

    def test_one_started_without_a_port_is_5554_only_when_it_is_the_only_one(self):
        self.listed('emulator.exe -avd phone', 'qemu-system.exe -avd phone')
        self.assertEqual(len(health.processes('emulator-5554')), 2)
        self.assertEqual(health.processes('emulator-5556'), [])
        self.listed('emulator.exe -avd phone', 'emulator.exe -avd tablet')
        self.assertEqual(health.processes('emulator-5554'), [])

    def test_the_command_kept_is_the_starters_not_qemus(self):
        mine = [(1, ['C:/sdk/qemu/qemu-system-x86_64.exe', '-avd', 'phone']), (2, ['C:/sdk/emulator.exe', '-avd', 'phone'])]
        self.assertEqual(health.command_of(mine), ['C:/sdk/emulator.exe', '-avd', 'phone'])


class Adb(Pretend):
    def test_offline_devices_are_reconnected_once(self):
        said = [types.SimpleNamespace(stdout='List\ne-1\toffline\n'), None, types.SimpleNamespace(stdout='List\ne-1\tdevice\n')]
        run = self.patch(health.subprocess, 'run', side_effect=said)
        self.assertEqual(health.connected(), ['e-1'])
        self.assertEqual(run.call_args_list[1][0][0][1:], ['reconnect', 'offline'])

    def test_adb_that_hangs_twice_stops_with_what_may_help(self):
        self.patch(health.subprocess, 'run', side_effect=health.subprocess.TimeoutExpired('adb', 20))
        with self.assertRaisesRegex(SystemExit, 'adb kill-server'): health.connected()

    def test_a_phone_on_wifi_found_again_in_adbs_list(self):
        self.patch(health, 'adb_says', return_value='List\nadb-x (2)._adb-tls-connect._tcp\tdevice\n')
        self.patch(health, 'answers', return_value=True)
        self.assertEqual(health.found_again('adb-x._adb-tls-connect._tcp'), 'adb-x (2)._adb-tls-connect._tcp')

    def test_a_cable_device_is_never_searched_for(self):
        says = self.patch(health, 'adb_says')
        self.assertEqual(health.found_again('987800398E12444'), '')
        says.assert_not_called()


if __name__ == '__main__': unittest.main()
