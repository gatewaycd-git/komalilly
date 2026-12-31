# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What the driver does on a device when it isn't fit or something lies over the app (INVENTORY.md, section 5):
STUCK and never FAIL when the device restarted or went away, windows of apps that hang, Android's crash window, the
app opened again after a crash, a worn-out emulator, a late step looked into. The device is pretend.
python -m unittest discover selftest"""
import contextlib
import io
import types
import unittest
from unittest import mock

from driver import droid
from driver.droid import Dev, Over, Stuck

PKG = 'app.example'


def button(x=10, y=20): return types.SimpleNamespace(x=x, y=y)


def device():
    """A Dev with no device behind it: what it would do on one is recorded."""
    d = Dev.__new__(Dev)
    d.serial, d.pkg, d.out, d.checks, d.halt, d.test = 'emulator-5554', PKG, '.', [], None, None
    d.on_check, d.stay, d.boot, d.closed = (lambda check: None), False, 'boot-1', 0
    d.ear = types.SimpleNamespace(jammed='', crashed=[], ended='', since=lambda t: [])
    d.sh, d.touch, d.read_screen = mock.Mock(return_value=''), mock.Mock(), mock.Mock()
    d.shot = mock.Mock(return_value='picture.png')
    d.look = mock.Mock(return_value=types.SimpleNamespace(labels=lambda: ['Home']))
    d.named_in_windows = mock.Mock(return_value=[])
    return d


def hung(*buttons): return types.SimpleNamespace(hung={**{b: button() for b in buttons}, 'alertTitle': types.SimpleNamespace(label='X isn’t responding')})


class Quiet(unittest.TestCase):
    def setUp(self):
        for p in (mock.patch.object(droid.time, 'sleep'), contextlib.redirect_stdout(io.StringIO())):
            p.__enter__()
            self.addCleanup(p.__exit__, None, None, None)
        self.d = device()


class Results(Quiet):
    def test_a_failure_on_a_device_that_restarted_is_stuck_not_fail(self):
        self.d.boot_id = mock.Mock(return_value='boot-2')
        with self.assertRaisesRegex(Stuck, 'restarted during the test'): self.d.add('the page opens', 'FAIL', 'it did not')
        self.assertEqual(self.d.checks, [])

    def test_a_device_that_went_away_says_so(self):
        self.d.boot_id = mock.Mock(return_value='')
        self.assertEqual(self.d.lost(), 'the device does not answer')

    def test_stuck_on_a_lost_device_says_why_it_is_lost(self):
        self.d.boot_id = mock.Mock(return_value='boot-2')
        self.d.add('the page opens', 'STUCK', 'no page')
        self.assertEqual(self.d.checks[0]['why'], 'the device was restarted during the test')

    def test_a_device_that_went_before_the_test_began_is_no_fault_of_the_tool(self):
        """23 Dec: it asked for the log since a moment that never came, and the device was dropped, not started again."""
        del self.d.boot    # as on a device that has done no test yet
        self.d.read_screen.side_effect = Stuck('the screen can not be read')
        with self.assertRaisesRegex(Stuck, 'can not be read'): self.d.begin()
        self.assertEqual(self.d.crashes(), [])
        self.d.add('could get on with the test', 'STUCK', 'the screen can not be read')
        self.assertEqual(self.d.checks[0]['result'], 'STUCK')

    def test_what_the_last_test_knew_is_forgotten_as_the_next_begins(self):
        self.d.since = '12-23 09:18:00.000'
        self.d.read_screen.side_effect = Stuck('gone')
        with self.assertRaises(Stuck): self.d.begin()
        self.assertEqual((self.d.since, self.d.boot), ('', ''))

    def test_a_pass_does_not_ask_the_device_whether_it_restarted(self):
        self.d.boot_id = mock.Mock(side_effect=AssertionError('asked'))
        self.d.add('the page opens', 'PASS')
        self.assertEqual(self.d.checks[0]['result'], 'PASS')


class AtTheEdge(Quiet):
    """Browse on Android 10 (23 Dec): a list from 349 to 1590, the button looked for at its upper edge, half hidden."""
    LIST = types.SimpleNamespace(box=(0, 349, 1080, 1590), h=1241, on=lambda what: what == 'scrollable')

    def swiped(self, y, *shown):
        s = types.SimpleNamespace(nodes=[self.LIST], H=1920, find=lambda rx: rx.strip('^$') in shown)
        self.d.swipe_in = mock.Mock()
        self.d.off_the_edge(s, types.SimpleNamespace(x=463, y=y, box=(266, y - 62, 660, y + 63)))
        return [c.args[1] for c in self.d.swipe_in.call_args_list]

    def test_it_is_brought_away_from_the_edge_it_is_at(self):
        self.assertEqual(self.swiped(346), [False], 'at the top, its middle already outside: what is above comes down')
        self.assertEqual(self.swiped(1500), [True], 'at the bottom: what is below comes up')
        self.assertEqual(self.swiped(1600), [True], 'at the bottom, its middle already outside')

    def test_nothing_is_moved_where_that_is_no_help(self):
        self.assertEqual(self.swiped(900), [], 'in the middle')
        self.assertEqual(self.swiped(1700), [], 'not in the list')
        self.assertEqual(self.swiped(346, 'Drag handle'), [], 'a sheet would close')


class Looking(Quiet):
    """reveal: what isn't on the screen is looked for further down, but never by a swipe that begins on a key."""
    def look_for(self, keyboard_top):
        far = types.SimpleNamespace(y=700)
        listed = types.SimpleNamespace(box=(0, 400, 1080, 1700), w=1080, h=1300, on=lambda what: what == 'scrollable')
        screen = types.SimpleNamespace(nodes=[listed], H=1920, find=lambda rx, i=0: None, key=lambda: 'the same',
                                       floor=lambda n: 1920, lists=lambda: [listed])
        clear = types.SimpleNamespace(find=lambda rx, i=0: far)
        self.d.still, self.d.guard, self.d.swipe_in = mock.Mock(return_value=screen), mock.Mock(), mock.Mock()
        self.d.keyboard_top, self.d.hide_keyboard = mock.Mock(return_value=keyboard_top), mock.Mock(return_value=clear)
        return self.d.reveal('Amber 03')[1] is far

    def test_the_keyboard_goes_before_a_swipe_would_begin_on_it(self):
        self.assertTrue(self.look_for(1015))
        self.d.swipe_in.assert_not_called()

    def test_the_keyboard_goes_also_where_it_leaves_no_list(self):
        far = types.SimpleNamespace(y=700)
        self.d.still = mock.Mock(return_value=types.SimpleNamespace(nodes=[], H=1080, find=lambda rx, i=0: None))
        self.d.keyboard_top = mock.Mock(return_value=500)
        self.d.hide_keyboard = mock.Mock(return_value=types.SimpleNamespace(find=lambda rx, i=0: far))
        self.assertIs(self.d.reveal('Root folder')[1], far)

    def test_without_one_it_swipes_at_once(self):
        self.assertFalse(self.look_for(1920))
        self.d.hide_keyboard.assert_not_called()
        self.assertGreater(self.d.swipe_in.call_count, 0)


class WindowsOverTheApp(Quiet):
    def test_the_apps_own_not_responding_is_a_crash(self):
        self.d.named_in_windows.return_value = [PKG]
        with self.assertRaisesRegex(Over, 'the app crashed or hangs'): self.d.not_responding(hung('aerr_close'))
        self.assertTrue(self.d.ear.crashed)

    def test_another_apps_is_closed_with_its_button(self):
        self.d.named_in_windows.return_value = ['com.other']
        self.d.not_responding(hung('aerr_close'))
        self.d.touch.assert_called_once_with(10, 20)

    def test_more_than_three_means_the_device_jammed(self):
        self.d.named_in_windows.return_value = ['com.other']
        for _ in range(3): self.d.not_responding(hung('aerr_close'))
        with self.assertRaisesRegex(Over, 'it jammed'): self.d.not_responding(hung('aerr_close'))

    def test_androids_own_means_the_device_jammed(self):
        self.d.named_in_windows.return_value = ['com.android.systemui']
        with self.assertRaisesRegex(Over, 'it jammed'): self.d.not_responding(hung('aerr_close'))
        self.d.touch.assert_not_called()

    def test_the_crash_window_is_closed_before_a_test(self):
        self.d.read_screen.side_effect = [hung('aerr_close'), types.SimpleNamespace(hung=None)]
        self.d.named_in_windows.return_value = [PKG]
        self.d.close_crash()
        self.assertIn('force-stop', self.d.sh.call_args[0][0])

    def test_a_crash_window_that_stays_is_stuck(self):
        self.d.read_screen.return_value = hung('aerr_close')
        self.d.named_in_windows.return_value = [PKG]
        with self.assertRaisesRegex(Stuck, "can't be closed"): self.d.close_crash()
        self.assertEqual(self.d.touch.call_count, 3)    # the gentle way first, then its button


class AfterACrash(Quiet):
    def setUp(self):
        super().setUp()
        for name in ('close_crash', 'from_now', 'pause'): setattr(self.d, name, mock.Mock())
        self.start = mock.patch.object(Dev, 'start').start()
        self.addCleanup(mock.patch.stopall)

    def test_an_app_that_opens_and_stays_is_fine(self):
        self.d.crashes = mock.Mock(return_value=[])
        self.d.sh.side_effect = lambda c, **k: '1234' if c.startswith('pidof') else ''
        self.assertEqual(self.d.opens_again(), '')

    def test_one_that_crashes_as_it_opens_says_so_after_two_tries(self):
        self.d.crashes = mock.Mock(return_value=['Process: app.example, PID 1'])
        self.assertIn('crashes when it is opened', self.d.opens_again())
        self.assertEqual(self.start.call_count, 2)

    def test_one_that_ends_by_itself_says_so(self):
        self.d.crashes = mock.Mock(return_value=[])
        self.assertEqual(self.d.opens_again(), 'the app ends by itself when it is opened')


class Fitness(Quiet):
    def test_a_fast_reader_with_nothing_for_a_moment_is_asked_again(self):
        """While it runs Android refuses the slow one, so only it can say what is there (30 Dec: 20 looks in vain)."""
        full = '<hierarchy><node text="Home" bounds="[0,0][10,10]"/></hierarchy>'
        self.d.halt, self.d.alive, self.d.size = None, mock.Mock(), lambda: (10, 10)
        self.d.quirk, self.d.adb = lambda *a: 20, mock.Mock(return_value='cat: /sdcard/u.xml: No such file or directory')
        self.d.reader = mock.Mock(); self.d.reader.dump_hierarchy.side_effect = ['<hierarchy/>'] * 5 + [full]
        with mock.patch('driver.droid.time.sleep'), mock.patch('driver.droid.fast_reader', return_value=self.d.reader), mock.patch('driver.droid.Screen', side_effect=lambda x, size: x):
            self.assertEqual(type(self.d).read_screen(self.d), full)

    def test_an_app_that_is_just_starting_is_waited_for(self):
        bar, app, other = (types.SimpleNamespace(pkg=p) for p in ('com.android.systemui', self.d.pkg, 'com.example.other'))
        self.d.until = lambda test, secs, what: app if test(app) else None
        self.d.stop = mock.Mock()
        type(self.d).guard(self.d, bar)
        self.d.stop.assert_not_called()
        type(self.d).guard(self.d, other)
        self.d.stop.assert_called_once()
        self.d.until = lambda *a: None    # the bar and nothing else, for good: that is said
        type(self.d).guard(self.d, bar)
        self.assertEqual(self.d.stop.call_count, 2)

    def test_a_jammed_device_is_unfit(self):
        self.d.ear.jammed = 'Android hangs'
        self.assertEqual(self.d.unfit(), 'the device jammed: Android hangs')

    def test_a_device_at_rest_is_fit(self):
        self.d.busy, self.d.alive = mock.Mock(return_value=.05), mock.Mock()
        self.assertEqual(self.d.worn_out(), '')

    def test_one_busy_with_nothing_to_do_is_worn_out_after_eight_looks(self):
        self.d.busy, self.d.alive = mock.Mock(return_value=.9), mock.Mock()
        self.assertEqual(self.d.worn_out(), 'the device is worn out: 90% busy with nothing to do')
        self.assertEqual(self.d.busy.call_count, 8)

    def test_wifi_that_is_on_and_not_connected_makes_it_unfit(self):
        """23 Dec, Android 8: its access point had failed as it started, and no download came."""
        self.d.sluggish, self.d.worn_out, self.d.alive = mock.Mock(return_value=''), mock.Mock(return_value=''), mock.Mock()
        self.d.sh = mock.Mock(return_value='1\n3: wlan0: <NO-CARRIER,BROADCAST,MULTICAST,UP> mtu 1500')
        with mock.patch.object(droid.time, 'time', side_effect=[0, 10, 30]):
            self.assertEqual(self.d.unfit(), 'its Wi-Fi is on, but not connected')

    def test_wifi_that_is_connected_off_or_not_there_is_no_reason(self):
        for said in ('1\n3: wlan0: <UP>\n    inet 192.168.232.2/21 brd 192.168.239.255', '0\n3: wlan0: <DOWN>',
                     '1\nDevice "wlan0" does not exist.', ''):
            self.d.sh = mock.Mock(return_value=said)
            self.assertEqual(self.d.without_wifi(), '', said)

    def test_with_stay_nothing_is_stopped_to_look(self):
        self.d.stay = True
        self.assertEqual(self.d.worn_out(), '')
        self.d.sh.assert_not_called()


class LateStep(Quiet):
    def setUp(self):
        super().setUp()
        self.d.adb = mock.Mock(return_value='ok')
        self.d.crashes = mock.Mock(return_value=[])
        self.d.began, self.d.usual, self.d.its_own, self.d.patient, self.d.meant_to_run = 0, 10, 60, False, False
        self.clock = mock.patch.object(droid.time, 'time', return_value=1000).start()
        self.addCleanup(mock.patch.stopall)

    def test_a_crash_ends_a_late_step_at_once(self):
        self.d.crashes.return_value = ['Process: app.example']
        with self.assertRaisesRegex(Over, 'crashed'): self.d.check_up()

    def test_an_app_that_is_gone_ends_it(self):
        self.d.meant_to_run = True
        with self.assertRaisesRegex(Over, 'not running any more'): self.d.check_up()

    def test_android_that_hangs_ends_it(self):
        self.d.adb.return_value = ''
        with self.assertRaisesRegex(Over, 'Android itself hangs'): self.d.check_up()

    def test_far_over_its_usual_time_ends_it_unless_on_its_second_try(self):
        with self.assertRaisesRegex(Over, 'this step is at'): self.d.check_up()
        self.d.patient = True
        self.d.check_up()
        self.assertEqual(self.d.due, 1000 + droid.LATE)

    def test_a_step_that_says_how_long_it_takes_is_due_at_twice_that_and_10_s(self):
        self.d.expect(usual=7, its_own=60)
        self.assertEqual(self.d.due, 1000 + 24)
        self.d.expect(usual=None, its_own=60)
        self.assertEqual(self.d.due, 1000 + droid.LATE)


if __name__ == '__main__': unittest.main()
