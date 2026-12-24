# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/droid.py: what of the system's lies over the app (Screen.covers), and how it is taken away (Dev.uncovered).
python -m unittest discover selftest"""
import types
import unittest
from unittest import mock

from driver import droid, steps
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


class Seen(unittest.TestCase):
    """Where an element is tapped that isn't all in view."""

    def test_the_part_in_its_list(self):
        s = screen('<node package="app.test" text="" bounds="[0,0][1080,2400]">'
                   '<node package="app.test" text="" scrollable="true" bounds="[100,300][900,700]">'
                   '<node package="app.test" text="Browse" clickable="true" bounds="[600,660][800,780]" />'
                   '<node package="app.test" text="Name" clickable="true" bounds="[600,400][800,500]" /></node>'
                   '<node package="app.test" text="Next" clickable="true" bounds="[600,725][800,830]" /></node>')
        self.assertEqual([s.find(f'^{n}$').seen() for n in ('Browse', 'Name', 'Next')], [(700, 680), (700, 450), (700, 777)])


    def test_under_a_bar_of_its_own_window(self):
        s = Screen('<hierarchy rotation="0"><node package="app.test" text="" bounds="[0,0][1920,1080]">'
                   '<node package="app.test" text="" scrollable="true" bounds="[200,600][1800,1080]">'
                   '<node package="app.test" text="Amber 01" clickable="true" bounds="[280,730][600,1080]" /></node></node>'
                   '<node package="app.test" text="" bounds="[0,940][1800,1080]">'
                   '<node package="app.test" text="Edit" clickable="true" bounds="[1100,950][1180,1070]" /></node></hierarchy>', (1920, 1080))
        book, edit = s.find('^Amber 01$'), s.find('^Edit$')
        self.assertEqual((s.floor(book), s.floor(edit)), (940, 1080))
        self.assertEqual((book.seen(s.floor(book)), edit.seen(s.floor(edit))), ((440, 835), (1140, 1010)))


class Lists(unittest.TestCase):
    """Which list is looked through first."""

    def test_the_open_choices_come_before_the_sheet_behind_them(self):
        node = lambda box, inner='', more='': f'<node package="app.test" text="" bounds="{box}" {more}>{inner}</node>'
        sheet = node('[0,0][1080,2400]', node('[400,200][1000,1000]', more='scrollable="true"') +
                     node('[0,300][400,2300]', more='scrollable="true"'))
        choices = node('[450,1000][900,1500]', node('[450,1000][900,1500]', more='scrollable="true"'))
        for windows in ((sheet, choices), (choices, sheet)):    # Android names them in either order
            self.assertEqual([b.box for b in screen(*windows).lists()],
                             [(450, 1000, 900, 1500), (0, 300, 400, 2300), (400, 200, 1000, 1000)])


class FurtherDown(unittest.TestCase):
    """steps.further_down: a card's button, where the card's name is out of view by the time the button comes."""

    def test_the_cards_own_button(self):
        # two cards of 700, each with its name at the top and Remove at the bottom, in a list that shows 400 at a time
        page = [(0, 'Flowers'), (650, 'Remove'), (700, 'Many Books'), (1350, 'Remove'), *((y, f'line {y}') for y in range(60, 1500, 90))]

        def at(scrolled):
            shown = [(600 + y - scrolled, t) for y, t in page if 0 <= y - scrolled <= 360]
            return screen('<node package="app.test" text="" bounds="[0,0][1080,2400]"><node package="app.test" text="" scrollable="true" '
                          'bounds="[500,600][1000,1000]">' + ''.join(f'<node package="app.test" text="{t}" bounds="[520,{y}][900,{y + 40}]" />'
                                                                      for y, t in shown) + '</node></node>')
        for name, start, button in (('Flowers', 0, 650), ('Many Books', 400, 1350)):
            place = [start]

            def swipe(box, down, part): place[0] = min(place[0] + int(400 * part), 1040)
            d = types.SimpleNamespace(guard=lambda s: None, swipe_in=swipe, still=lambda n: at(place[0]),
                                      reveal=lambda rx: (at(place[0]), at(place[0]).find(rx)))
            s, n = steps.further_down(d, f'^{name}$', '^Remove$')
            self.assertEqual(n.box[1] - 600 + place[0], button, name)


class SwitchOf(unittest.TestCase):
    """driver/steps.py: which switch a label's is."""

    def rows(self, *rows):
        """Each: label, where it and the text under it begin and end, and where the middle of its switch is (or None)."""
        def nodes(name, top, mid, end, at):
            words = f'<node package="app.test" text="{name}" bounds="[100,{top}][500,{mid}]" />'
            if end: words += f'<node package="app.test" text="about {name}" bounds="[100,{mid}][500,{end}]" />'
            return words + (f'<node package="app.test" text="" checkable="true" bounds="[560,{at - 40}][700,{at + 40}]" />' if at else '')
        return screen('<node package="app.test" text="" bounds="[0,0][1080,2400]">' + ''.join(nodes(*r) for r in rows) + '</node>')

    def test_beside_a_label_of_one_line(self):
        s = self.rows(('Wi-Fi', 100, 160, 220, 160), ('Sound', 300, 360, 420, 360))
        self.assertEqual([steps.switch_of(s, l).y for l in ('^Wi-Fi$', '^Sound$')], [160, 360])

    def test_in_the_middle_of_a_tall_row(self):
        s = self.rows(('Wi-Fi', 100, 160, 220, 160), ('Hide', 300, 430, 900, 600), ('Sound', 1000, 1060, 1120, 1060))
        self.assertEqual(steps.switch_of(s, '^Hide$').y, 600)

    def test_a_label_without_one_does_not_get_the_next_ones(self):
        s = self.rows(('About', 100, 160, 220, None), ('Wi-Fi', 300, 360, 420, 360))
        self.assertIsNone(steps.switch_of(s, '^About$'))
        s = self.rows(('About', 100, 160, None, None), ('Wi-Fi', 200, 260, 320, 260))
        self.assertIsNone(steps.switch_of(s, '^About$'))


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
