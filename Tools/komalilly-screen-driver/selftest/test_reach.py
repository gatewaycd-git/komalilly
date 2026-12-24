# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The line from a device to a server on this computer: one that can't be set up is mended, or said.
python -m unittest discover selftest"""
import unittest
from unittest import mock

from driver.app import App
from driver.droid import Stuck


class Device(App):
    """Refuses the line until its adb was started anew so many times."""

    def __init__(self, refuses): self.refuses, self.lines, self.list, self.said = refuses, {}, '', []

    def adb(self, *a, timeout=90, raw=False):
        self.said.append(a)
        if a[:1] == ('shell',): self.refuses -= 1
        elif a == ('reverse', '--list'): return self.list
        elif a[0] == 'reverse' and self.refuses <= 0: self.list = f'host-10 {a[1]} {a[2]}\n'
        return ''


class Reach(unittest.TestCase):
    def setUp(self):
        for name in ('time.sleep',):
            patch = mock.patch(f'driver.app.{name}'); patch.start(); self.addCleanup(patch.stop)

    def test_a_line_that_takes_is_set_once(self):
        d = Device(0); d.reach('http://127.0.0.1:25601')
        self.assertEqual(d.said, [('reverse', 'tcp:25601', 'tcp:25601'), ('reverse', '--list')])

    def test_a_refused_one_is_set_after_adb_on_the_device_was_started_anew(self):
        d = Device(1); d.reach('127.0.0.1:25601')
        self.assertIn('tcp:25601 tcp:25601', d.list)

    def test_one_that_never_takes_is_said(self):
        with self.assertRaisesRegex(Stuck, '25601'): Device(9).reach('localhost:25601')

    def test_another_computer_needs_no_line(self):
        d = Device(9); d.reach('http://192.168.1.5:25600')
        self.assertEqual(d.said, [])


if __name__ == '__main__': unittest.main()
