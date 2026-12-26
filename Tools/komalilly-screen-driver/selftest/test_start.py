# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The app is opened, also where its folder picker was left open by a test that was ended (25 Dec: the tablet waited for good)."""
import types
import unittest

from driver.droid import Dev

FILES = 'com.google.android.documentsui'


class Start(unittest.TestCase):
    def device(self, fronts, runs):
        """fronts: what is in front after each opening."""
        d = Dev.__new__(Dev)
        d.pkg, d.on_side, d.said, fronts = 'app.x', None, [], list(fronts)
        d.wake = lambda: None

        def sh(command, **_):
            d.said.append(command.split(' -')[0])
            if command.startswith('cmd package'): return 'app.x/.Main'
            return runs if command.startswith('pidof') else ''

        d.sh = sh
        d.until = lambda *_: types.SimpleNamespace(pkg=fronts.pop(0), wide=False)
        return d

    def test_it_is_opened_once(self):
        d = self.device(['app.x'], '123')
        d.start()
        self.assertEqual(d.said.count('am start'), 1)
        self.assertTrue(d.meant_to_run)

    def test_a_picker_left_open_is_closed(self):
        d = self.device([FILES, 'app.x'], '')
        d.start()
        self.assertEqual(d.said[-2:], [f'am force-stop {FILES}', 'am start'])

    def test_a_picker_of_the_app_that_runs_stays(self):
        d = self.device([FILES], '123')
        d.start()
        self.assertEqual(d.said.count('am start'), 1)
        self.assertFalse([c for c in d.said if 'force-stop' in c])


if __name__ == '__main__': unittest.main()
