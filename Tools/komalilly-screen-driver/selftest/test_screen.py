# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/droid.py: what of the system's lies over the app (Screen.covers), and how it is taken away (Dev.uncovered).
python -m unittest discover selftest"""
import unittest
from unittest import mock

from driver import droid
from driver.droid import Screen

W, H = 1080, 2400
APP = f'<node package="app.test" class="android.widget.FrameLayout" text="" bounds="[0,0][{W},{H}]"><node package="app.test" text="Open" bounds="[100,200][400,300]" /></node>'
STATUS_BAR = f'<node package="com.android.systemui" text="" bounds="[0,0][{W},136]" />'
NAV_BAR = f'<node package="com.android.systemui" text="" bounds="[0,{H - 130}][{W},{H}]" />'
BANNER = f'<node package="com.android.systemui" text="Download finished" bounds="[24,60][{W - 24},420]" />'
SHADE = f'<node package="com.android.systemui" text="Notifications" bounds="[0,0][{W},{H}]" />'
VOLUME = f'<node package="com.android.systemui" text="" bounds="[{W - 160},700][{W},1500]" />'


def screen(*windows): return Screen(f'<hierarchy rotation="0">{"".join(windows)}</hierarchy>', (W, H))


class Covers(unittest.TestCase):
    def test_the_bars_and_the_volume_cover_nothing(self):
        self.assertEqual(screen(APP, STATUS_BAR, NAV_BAR, VOLUME).covers, [])

    def test_a_banner_covers_the_top(self):
        self.assertEqual(screen(APP, STATUS_BAR, BANNER).covers, [(24, 60, W - 24, 420)])

    def test_the_shade_covers_all(self):
        self.assertEqual(screen(APP, SHADE).covers, [(0, 0, W, H)])

    def test_a_landscape_status_bar_is_still_a_bar(self):
        wide = Screen(f'<hierarchy rotation="1">{APP}<node package="com.android.systemui" text="" bounds="[0,0][2400,80]" /></hierarchy>', (W, H))
        self.assertEqual(wide.covers, [])


class Got(unittest.TestCase):
    """What the log says of a tap that brought nothing: as Android 8, 12 and 17 write down their last touches."""

    def said(self, dump):
        d = mock.Mock(spec=['sh'])
        if isinstance(dump, Exception): d.sh.side_effect = dump
        else: d.sh.return_value = dump
        return droid.Dev.got(d, 189, 1411)

    def test_it_says_whether_android_got_the_tap(self):
        old = 'MotionEvent(deviceId=0, source=0x00001002, action=0, xPrecision=1.0, displayId=0, pointers=[0: ({}, 1411.0)]), policyFlags=0x6b000000, age=37207.9ms\n'
        new = 'MotionEvent(deviceId=-1, eventTime=4831322000000ns, source=TOUCHSCREEN, displayId=0,action=DOWN, xCursorPosition=nan, pointers=[0: ({}, 1411.0)]), policyFlags=0x6b0000\n'
        for line in (old, new):
            self.assertEqual(self.said('RecentQueue: length=2\n' + line.format('523.0') + line.format('189.0')), 'Android got it, so the app did nothing with it')
            self.assertEqual(self.said('RecentQueue: length=1\n' + line.format('523.0')), 'Android never got it')
            self.assertEqual(self.said(line.format('189.0') + 'RecentQueue: length=0\n'), 'whether Android got it is not known', 'only its last touches count')

    def test_a_device_that_does_not_say_changes_nothing(self):
        for dump in ('', droid.Over('too slow')): self.assertEqual(self.said(dump), 'whether Android got it is not known')


class Uncovered(unittest.TestCase):
    """Dev.uncovered with a device that shows, one after the other, what it is given."""

    def device(self, *shown):
        d = mock.Mock()
        d.read_screen.side_effect = list(shown)
        d.uncovered = lambda s: droid.Dev.uncovered(d, s)
        return d

    @mock.patch('time.sleep')
    def test_a_banner_that_goes_by_itself_is_left_alone(self, _):
        d = self.device(screen(APP, BANNER), screen(APP))
        after = d.uncovered(screen(APP, BANNER))
        self.assertEqual(after.covers, [])
        d.sh.assert_not_called()

    @mock.patch('time.time', side_effect=[0, *range(1, 100)])
    @mock.patch('time.sleep')
    def test_a_banner_that_stays_is_pushed_up(self, *_):
        d = mock.Mock()
        d.read_screen.side_effect = lambda: screen(APP) if d.sh.called else screen(APP, BANNER)    # until it is swiped
        after = droid.Dev.uncovered(d, screen(APP, BANNER))
        self.assertEqual(after.covers, [])
        swiped = [c.args[0] for c in d.sh.call_args_list]
        self.assertEqual(len(swiped), 1)
        self.assertRegex(swiped[0], r'^input swipe 540 412 540 20 250$', 'upwards, from its bottom edge')

    @mock.patch('time.sleep')
    def test_the_shade_is_closed_at_once(self, _):
        d = self.device(screen(APP))
        after = d.uncovered(screen(APP, SHADE))
        self.assertEqual(after.covers, [])
        d.sh.assert_called_once_with('cmd statusbar collapse')


if __name__ == '__main__': unittest.main()
