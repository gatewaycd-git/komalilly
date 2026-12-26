# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Device quirks (parts/quirks.py, quirks.yaml, quirks/; FRAME-PLAN.md section 6 and step 5): a device's traits read
from what it says of itself, the packages chosen by them, a hook done by the first package that has it and by the
core otherwise; what quirks.yaml says wrong is said and left out; on pretend devices that claim traits, each device
uses only its own. python -m unittest discover selftest"""
import importlib.util
import json
import re
import tempfile
import types
import unittest
from pathlib import Path

from driver.home import HOME
from parts import quirks
from selftest.pretend import setup
from selftest.test_pretend import QUICK, events, points, until


class Said:
    """A device that says what it is given to say, and writes down what it was told to do."""

    def __init__(self, serial='x', **props):
        self.serial, self.props, self.done = serial, props, []

    def sh(self, command):
        self.done.append(command)
        if command.startswith('getprop '): return self.props.get(command.split()[1], '')
        return 'package:com.android.documentsui' if 'pm list packages' in command else ''


def folder_with(yaml_text, **packages):
    place = Path(tempfile.mkdtemp(prefix='quirks-'))
    (place / 'quirks').mkdir()
    (place / 'quirks.yaml').write_text(yaml_text, encoding='utf8')
    for name, text in packages.items(): (place / 'quirks' / f'{name}.py').write_text(text, encoding='utf8')
    return place / 'quirks.yaml', place / 'quirks'


class Traits(unittest.TestCase):
    def test_read_from_what_the_device_says(self):
        d = Said('emulator-5554', **{'ro.build.version.release': '8.1.0', 'ro.product.manufacturer': 'Motorola'})
        self.assertEqual(quirks.traits(d), {'android': 8, 'maker': 'motorola', 'emulator': True, 'width': None, 'height': None, 'dp': None})
        preview = Said('R5', **{'ro.build.version.release': 'Baklava', 'ro.build.version.sdk': '36', 'ro.boot.qemu': '1'})
        self.assertEqual(quirks.traits(preview), {'android': 16, 'maker': None, 'emulator': True, 'width': None, 'height': None, 'dp': None})

    def test_the_screen_as_it_is_set_now(self):
        d = Said()
        for said, has in (('Physical size: 720x1604\nPhysical density: 260\n', (720, 1604, 443)),
                          ('Physical size: 1080x2400\nOverride size: 720x1604\nPhysical density: 420\nOverride density: 320', (720, 1604, 360)),
                          ('Physical size: 2560x1600\nPhysical density: 320', (2560, 1600, 800)),
                          ('Physical size: 720x1604', (720, 1604, None)), ('Physical density: 0', (None, None, None)), ('', (None, None, None))):
            with self.subTest(said):
                d.sh = lambda c: said
                self.assertEqual(tuple(quirks.screen(d).values()), has)

    def test_a_quirk_can_be_chosen_by_the_screen_and_one_that_does_not_say_has_it_not(self):
        path, folder = folder_with('quirks:\n  - when: {dp: < 600, height: 1604}\n    use: [a]\n', a='')
        for has, names in (({'dp': 443, 'height': 1604}, ['a']), ({'dp': 800, 'height': 1604}, []), ({'dp': None, 'height': 1604}, []), ({}, [])):
            self.assertEqual(quirks.chosen(has, path, folder), (names, []))
        quirks.check(path, folder)
        path.write_text('quirks:\n  - when: {maker: tcl, dp: small}\n    use: [a]\n', encoding='utf8')
        with self.assertRaises(SystemExit) as said: quirks.check(path, folder)
        self.assertIn('entry 1: dp is a number: "small" is not one', str(said.exception))

    def test_a_device_that_can_not_say_has_unknown_traits_and_no_quirk(self):
        class Mute:
            serial = 'phone'
            def sh(self, command): raise OSError('gone')
        has = quirks.traits(Mute())
        self.assertEqual(has, {'android': None, 'maker': None, 'emulator': False, 'width': None, 'height': None, 'dp': None})
        self.assertNotIn('browse-folder-from-the-top', quirks.chosen(has)[0], 'only what every device has')

    def test_fits(self):
        self.assertTrue(quirks.fits('android', '<= 9', 8))
        self.assertFalse(quirks.fits('android', '<= 9', 10))
        self.assertTrue(quirks.fits('android', 10, 10))
        self.assertTrue(quirks.fits('maker', 'Motorola', 'motorola'))
        self.assertTrue(quirks.fits('emulator', True, True))
        self.assertFalse(quirks.fits('emulator', True, False))
        self.assertFalse(quirks.fits('android', '<= 9', None), 'an unknown trait fits nothing')
        with self.assertRaises(ValueError): quirks.fits('android', '<= nine', 8)


class Choosing(unittest.TestCase):
    def test_every_fitting_entry_in_order_once(self):
        path, folder = folder_with('quirks:\n  - when: {android: <= 10}\n    use: [b, a]\n  - when: {maker: motorola}\n    use: [a, c]\n',
                                   a='', b='', c='')
        self.assertEqual(quirks.chosen({'android': 10, 'maker': 'motorola'}, path, folder), (['b', 'a', 'c'], []))
        self.assertEqual(quirks.chosen({'android': 12, 'maker': 'google'}, path, folder), ([], []))

    def test_what_this_driver_does_not_know_is_said_and_left_out_the_rest_goes_on(self):
        path, folder = folder_with('quirks:\n  - when: {colour: red}\n    use: [a]\n  - when: {android: <= 10}\n    use: [gone, a]\n'
                                   '  - when: {android: 10}\n  - when: {android: <= ten}\n    use: [a]\n', a='')
        names, said = quirks.chosen({'android': 10}, path, folder)
        self.assertEqual(names, ['a'])
        self.assertEqual(said, ['quirks.yaml, entry 1 asks for colour, which this driver can not tell of a device: left out',
                                'quirks.yaml, entry 2 uses gone, and there is no quirks/gone.py: left out',
                                'quirks.yaml, entry 3 is not written as "when: {trait: value}" and "use: [package]": left out',
                                'quirks.yaml, entry 4: android is a number: "<= ten" is not one: left out'])

    def test_what_only_a_project_asks_for_is_left_out_where_the_project_is_not(self):
        path, folder = folder_with('quirks:\n  - when: {}\n    project: elsewhere\n    use: [a]\n', a='def only_theirs(d): pass\n')
        self.assertEqual(quirks.chosen({}, path, folder), ([], []))
        quirks.check(path, folder)
        path.write_text('quirks:\n  - when: {}\n    project: komalilly\n    use: [a]\n', encoding='utf8')
        self.assertEqual(quirks.chosen({}, path, folder), (['a'], []))
        with self.assertRaises(SystemExit): quirks.check(path, folder)

    def test_a_file_that_can_not_be_read_uses_no_quirk_and_says_so(self):
        path, folder = folder_with('quirks: [unclosed\n')
        self.assertEqual(quirks.chosen({'android': 9}, path, folder), ([], ['quirks.yaml can not be read (ParserError): no quirk is used']))

    def test_the_check_of_a_core_refuses_what_would_be_left_out(self):
        path, folder = folder_with('quirks:\n  - when: {maker: motorola}\n    use: [gone]\n')
        with self.assertRaises(SystemExit) as said: quirks.check(path, folder)
        self.assertIn('entry 1 uses gone, and there is no quirks/gone.py', str(said.exception))
        quirks.check()    # the driver's own is in order

    def test_described(self):
        self.assertEqual(quirks.described({'android': 10, 'maker': 'motorola', 'emulator': False}, ['a']), 'Android 10, motorola; quirks: a')
        self.assertEqual(quirks.described({'android': None, 'maker': None, 'emulator': True}, []), 'Android ?, maker ?, an emulator; quirks: none')
        self.assertEqual(quirks.described({'android': 16, 'maker': 'motorola', 'width': 720, 'height': 1604, 'dp': 443}, []), 'Android 16, motorola, 720 x 1604 (443 dp); quirks: none')


class Hooks(unittest.TestCase):
    def test_the_first_package_with_the_hook_does_it_otherwise_the_core(self):
        path, folder = folder_with('', a='def greet(d, x): return None\n', b='def greet(d, x): return f"b {x}"\n', c='def greet(d, x): return "c"\n')
        one = quirks.Quirks(['a', 'b', 'c'], folder)
        self.assertEqual(one.ask(None, 'greet', 1), 'b 1', 'a gave nothing back: the next one did it')
        self.assertIsNone(one.ask(None, 'other'), 'no package has it: the core does its own')

    def test_a_package_that_can_not_load_is_said_and_the_device_goes_on_without_it(self):
        path, folder = folder_with('', a='raise ValueError("oops")\n', b='def greet(d): return "b"\n')
        one = quirks.Quirks(['a', 'b'], folder)
        self.assertEqual(one.ask(None, 'greet'), 'b')
        self.assertEqual(one.said, ['the quirk a can not be loaded (ValueError: oops): this device goes on without it'])


class Changed(unittest.TestCase):
    """quirks.yaml and quirks/ changed while a run goes on: taken before the device's next test, and what can't be used
    never takes away what is in use."""

    def setUp(self):
        self.path, self.folder = folder_with('quirks:\n  - when: {android: 10}\n    use: [a]\n', a='def greet(d): return "a 1"\n')
        self.d = Said('x', **{'ro.build.version.release': '10'})
        self.d.traits, self.d.quirks, _ = quirks.for_device(self.d, self.path, self.folder)
        # only what is asked for here: the driver's code never asks "greet"
        for name, value in (('asked', lambda core=None: {'greet'}),):
            before = getattr(quirks, name)
            setattr(quirks, name, value)
            self.addCleanup(setattr, quirks, name, before)

    def write(self, name, text): (self.folder / f'{name}.py').write_text(text, encoding='utf8')
    def renew(self): return quirks.renew(self.d, self.path, self.folder)
    def greeted(self): return self.d.quirks.ask(self.d, 'greet')

    def test_nothing_changed_nothing_is_said_and_the_device_is_asked_nothing(self):
        self.d.done, was = [], self.d.quirks
        self.assertEqual((self.renew(), self.d.done), ([], []))
        self.assertIs(self.d.quirks, was)

    def test_a_changed_package_is_taken_also_within_the_same_second_and_of_the_same_size(self):
        was = self.d.quirks.versions['a']
        self.write('a', 'def greet(d): return "a 2"\n')
        said = self.renew()
        self.assertEqual((self.greeted(), said), ('a 2', [f"the quirk a was changed: version {self.d.quirks.versions['a']} from now on"]))
        self.assertNotEqual(self.d.quirks.versions['a'], was)
        self.assertEqual(self.renew(), [], 'said once')

    def test_packages_come_and_go_with_quirks_yaml(self):
        self.write('b', 'def greet(d): return "b"\n')
        self.path.write_text('quirks:\n  - when: {android: 10}\n    use: [b]\n', encoding='utf8')
        said = ' | '.join(self.renew())
        self.assertIn('the quirk b is used from now on', said)
        self.assertIn('the quirk a is not used any more', said)
        self.assertEqual((self.greeted(), self.d.quirks.names, list(self.d.quirks.versions)), ('b', ['b'], ['b']))

    def test_one_that_can_not_be_used_leaves_the_version_before(self):
        for text, why in (('def greet(:\n', 'SyntaxError'), ('raise ValueError("oops")\n', 'ValueError: oops'),
                          ('import os; os._exit(7)\n', 'it ended the program it was tried in (with 7)'),
                          ('raise SystemExit("bye")\n', 'bye'), ('def welcome(d): pass\n', 'never asks for')):
            with self.subTest(text):
                self.write('a', text)
                said = self.renew()
                self.assertEqual(len(said), 1)
                self.assertIn('the quirk a was changed, but can not be used', said[0])
                self.assertIn(why, said[0])
                self.assertEqual((self.greeted(), self.renew()), ('a 1', []), 'the one before, and said once')
        self.write('a', 'def greet(d): return "a 3"\n')
        self.renew()
        self.assertEqual(self.greeted(), 'a 3', 'put right: taken')

    def test_one_that_never_ends_loading_leaves_the_version_before(self):
        before, quirks.TRY = quirks.TRY, 1
        self.addCleanup(setattr, quirks, 'TRY', before)
        self.write('a', 'while True: pass\n')
        self.assertIn('it was not loaded after 1 s', self.renew()[0])
        self.assertEqual(self.greeted(), 'a 1')

    def test_a_quirks_yaml_not_in_order_leaves_the_choice_as_it_was(self):
        for text in ('quirks: [unclosed\n', 'quirks:\n  - when: {andriod: 10}\n    use: [a]\n', 'quirks:\n  - when: {android: 10}\n    use: [gone]\n', None):
            with self.subTest(text):
                if text is None: self.path.unlink()
                else: self.path.write_text(text, encoding='utf8')
                said = self.renew()
                self.assertIn('is not in order', said[0])
                self.assertIn('keeps the quirks it has', said[0])
                self.assertEqual((self.greeted(), self.renew()), ('a 1', []))

    def test_a_package_whose_file_is_gone_stays_while_it_is_named(self):
        (self.folder / 'a.py').unlink()
        said = self.renew()
        self.assertEqual(len(said), 1, said)
        self.assertIn('there is no quirks/a.py', said[0])
        self.assertEqual(self.greeted(), 'a 1')

    def test_a_package_is_what_its_file_holds_not_what_python_kept_of_it(self):
        self.assertFalse((self.folder / '__pycache__').exists())


class OpenWith(unittest.TestCase):
    """The first quirk moved out of the core: Android 9 and older are walked to a folder, as before 21 Dec."""

    def device(self, release):
        module = importlib.util.spec_from_file_location('open_with_under_test', HOME / 'modules' / 'open_with.py')
        open_with = importlib.util.module_from_spec(module)
        module.loader.exec_module(open_with)
        d = Said('phone', **{'ro.build.version.release': release})
        d.until = lambda *_: True
        d.taps = []
        d.tap = lambda label: d.taps.append(label)
        d.stop = lambda why: self.fail(why)
        from driver.droid import Dev
        d.quirk = lambda hook, *args: Dev.quirk(d, hook, *args)
        d.quirks = quirks.for_device(d)[1]
        return open_with, d

    def test_android_9_is_walked_to_the_folder(self):
        open_with, d = self.device('9')
        open_with.show_folder(d, 'Comics/New')
        self.assertTrue(any('android.provider.action.BROWSE' in c for c in d.done))
        self.assertEqual(d.taps, ['^Comics$', '^New$'])

    def test_android_10_is_asked_for_the_folder(self):
        open_with, d = self.device('10')
        open_with.show_folder(d, 'Comics/New')
        self.assertTrue(any('vnd.android.document/directory' in c and 'Comics%2FNew' in c for c in d.done))
        self.assertEqual(d.taps, [])

    def with_copies(self, serial, *labels):
        """The app under test (app.one.test) beside two other builds of it, and Android asking with which to open."""
        open_with, d = self.device('14')
        d.serial, d.pkg = serial, 'app.one.test'
        packages = ('app.one', 'app.one.test', 'app.one.store', 'app.onerous')
        d.done.clear()    # what was asked of it to choose its quirks
        d.sh = lambda c: d.done.append(c) or ('\n'.join(f'package:{p}' for p in packages) if 'pm list' in c else '')
        node = lambda label: types.SimpleNamespace(label=label, w=9, h=9)
        find = lambda rx: next((n for n in map(node, labels) if re.search(rx, n.label)), None)
        d.look = lambda: types.SimpleNamespace(pkg='android', nodes=[node(x) for x in labels], find=find)
        return open_with, d

    def test_on_an_emulator_the_other_copies_are_off_for_as_long_as_a_file_is_opened(self):
        open_with, d = self.with_copies('emulator-5554')
        with self.assertRaises(KeyError), open_with.only_this_copy(d):
            self.assertEqual(d.done[1:], ['pm disable-user --user 0 app.one', 'pm disable-user --user 0 app.one.store'])
            raise KeyError('whatever goes wrong meanwhile')
        self.assertEqual(d.done[3:], ['pm enable app.one', 'pm enable app.one.store'])

    def test_a_real_device_is_left_as_it_is_and_no_copy_is_guessed(self):
        open_with, d = self.with_copies('ZY22', 'Open with One', 'Just once', 'Use a different app', 'One')
        with open_with.only_this_copy(d): self.assertEqual(d.done, [])
        d.stop = lambda why: (_ for _ in ()).throw(RuntimeError(why))
        with self.assertRaises(RuntimeError) as said: open_with.chosen(d, 'One')[2]()
        self.assertIn('beside app.one.test there is app.one, app.one.store', str(said.exception))
        self.assertEqual(d.taps, [])

    def asking(self, order, told=True, last=None, more=()):
        """A real device that asks with which of several apps called One, in this order. Held down, a row opens the page
        of its app in Settings; that names the package (told) or doesn't. last: the one chosen last, on top, which is
        named nowhere. more: what Android offers too, further down than the screen goes."""
        order = [*([last] if last else []), *order]
        open_with, d = self.with_copies('ZY22')
        now = types.SimpleNamespace(shown='question', settings=None, picked=None, opened=[])
        def look():
            if now.shown == 'question':
                nodes = [types.SimpleNamespace(label='Open with One' if last and not i else 'One', w=9, h=9, x=5, y=100 * i) for i in range(len(order))]
                nodes.append(types.SimpleNamespace(label='Just once', w=9, h=9, x=9, y=900))
                pkg = 'android'
            else: nodes, pkg = [], {'settings': 'com.android.settings', 'files': 'documentsui', 'app': now.picked}[now.shown]
            return types.SimpleNamespace(pkg=pkg, nodes=nodes, find=lambda rx: next((n for n in nodes if re.search(rx, n.label)), None))
        was = d.sh
        def sh(command):
            if command.startswith('input swipe'): now.shown, now.settings = 'settings', order[int(command.split()[3]) // 100]
            if command == 'dumpsys activity activities':
                return 'Intent { act=VIEW dat=content://x/a.cbt typ=application/octet-stream cmp=android/com.android.internal.app.ResolverActivity }'
            if 'query-activities' in command: return ''.join(f'  {p}/x.MainActivity\n' for p in [*order, *more, 'com.other'])
            if 'dat=package' in command: return f'dat=package:{now.settings}\n' if told else ''
            return was(command)
        def tap(rx): now.picked = now.picked or last; now.shown = 'app'; now.opened.append(now.picked)
        d.look, d.sh, d.tap = look, sh, tap
        d.until = lambda test, secs, what: (s := look()) and test(s) and s or None
        d.press_back = lambda: setattr(now, 'shown', 'files')
        d.touch = lambda x, y: setattr(now, 'picked', order[y // 100])
        d.stop = lambda why: (_ for _ in ()).throw(RuntimeError(why))
        return open_with.chosen(d, 'One', lambda: setattr(now, 'shown', 'question'))[2], now

    def test_on_a_real_device_the_row_of_the_app_under_test_is_found(self):
        for order in (['app.one.test', 'app.one'], ['app.one', 'app.one.store', 'app.one.test'], ['app.one', 'app.one.test', 'app.one.store']):
            choose, now = self.asking(order)
            choose(); self.assertEqual((now.opened, now.shown), ([], 'question'), 'nothing is opened to find it')
            choose(); self.assertEqual(now.opened, ['app.one.test'])

    def test_the_app_chosen_last_is_known_by_the_others(self):
        choose, now = self.asking(['app.one', 'app.one.store'], last='app.one.test')
        choose(); self.assertEqual(now.opened, [])
        choose(); self.assertEqual(now.opened, ['app.one.test'])
        choose, now = self.asking(['app.one', 'app.one.test'], last='app.one.store')
        choose(); choose(); self.assertEqual(now.opened, ['app.one.test'], "somebody's own is on top: ours further down")

    def test_the_app_chosen_last_is_not_taken_while_another_could_be_it(self):
        choose, now = self.asking(['app.one'], last='app.one.store', more=['app.one.test'])
        choose(); now.shown = 'question'
        with self.assertRaises(RuntimeError): choose()
        self.assertEqual(now.opened, [])

    def test_no_copy_is_guessed_where_android_does_not_name_them(self):
        choose, now = self.asking(['app.one', 'app.one.test'], told=False)
        choose(); now.shown = 'question'
        with self.assertRaises(RuntimeError): choose()
        self.assertEqual(now.opened, [])

    def test_the_only_one_of_its_name_is_chosen_for_this_time(self):
        open_with, d = self.with_copies('ZY22', 'Open with One', 'Just once', 'Use a different app', 'One Drive')
        open_with.chosen(d, 'One')[2]()
        self.assertEqual(d.taps, [open_with.ONCE])


class OutsideTheCore(unittest.TestCase):
    """Owner, 21 Dec: "what if a core is switched in that doesn't have the quirks in it?" They are not in it."""

    def test_the_quirks_are_not_part_of_a_core_snapshot(self):
        from driver import core
        self.assertNotIn('quirks.yaml', core.FILES)
        self.assertNotIn('quirks', core.FOLDERS)
        self.assertFalse(any(name.startswith('quirks') for name in core.files()))
        self.assertEqual(quirks.root(), HOME)

    def test_a_core_that_never_asks_a_hook_in_use_is_refused(self):
        path, folder = folder_with('quirks:\n  - when: {}\n    use: [shade]\n', shade='def woken(d): pass\n')
        core = Path(tempfile.mkdtemp(prefix='core-'))
        (core / 'driver').mkdir()
        (core / 'driver' / 'droid.py').write_text("def wake(self): self.sh('wm dismiss-keyguard')\n", encoding='utf8')
        with self.assertRaises(SystemExit) as said: quirks.check(path, folder, core)
        self.assertIn('the quirk shade has woken, which this core never asks for: it would do nothing', str(said.exception))
        (core / 'driver' / 'droid.py').write_text("def wake(self): self.quirks_every('woken')\n", encoding='utf8')
        quirks.check(path, folder, core)

    def test_every_device_has_the_quirks_that_were_in_the_core_before(self):
        moved = ['picker-show-internal-storage', 'picker-allow-access-button', 'picker-select-button', 'turn-again-after-start',
                 'screen-dump-tries', 'close-the-shade', 'wait-past-the-waiting-page', 'first-page-look-again',
                 'status-bar-for-a-moment', 'open-by-name-in-files']
        for has in ({'android': None, 'maker': None, 'emulator': False}, {'android': 17, 'maker': 'google', 'emulator': True}):
            self.assertEqual(quirks.chosen(has)[0][:10], moved)

    def test_those_tied_to_traits_are_on_those_devices_only(self):
        more = lambda **has: quirks.chosen(has)[0][10:]
        self.assertEqual(more(android=8, emulator=True), ['browse-folder-from-the-top', 'wifi-needs-root', 'battery-is-made-up', 'write-over-without-dd'])
        self.assertEqual(more(android=8, emulator=False), ['browse-folder-from-the-top', 'write-over-without-dd'])
        self.assertEqual(more(android=12, emulator=True), ['battery-is-made-up'])
        self.assertEqual(more(android=16, emulator=False), ['asks-about-notifications'])


class Moved(unittest.TestCase):
    """Each quirk that was in the core does what the core did (before 21 Dec), now from its package."""

    def package(self, name):
        return dict(quirks.Quirks([name]).packages)[name]

    def test_close_the_shade(self):
        d = Said()
        self.package('close-the-shade').woken(d)
        self.assertEqual(d.done, ['cmd statusbar collapse'])

    def test_screen_dump_tries(self):
        self.assertEqual(self.package('screen-dump-tries').screen_dump_tries(Said()), 20)

    def test_picker_allow_access_button(self):
        import re
        labels = self.package('picker-allow-access-button').picker_use_labels(Said())
        self.assertTrue(re.fullmatch('^(' + '|'.join(labels) + ')$', 'ALLOW ACCESS TO "Comics"'))

    def test_turn_again_after_start(self):
        d = Said()
        d.sh = lambda c: (d.done.append(c), '1' if 'get' in c else '')[1]
        d.turned_to = None
        self.assertTrue(self.package('turn-again-after-start').turned_wrong_after_start(d))
        self.assertEqual(d.done, ['settings get system user_rotation', 'settings put system user_rotation 0', 'settings put system user_rotation 1'])

    def test_turn_again_goes_by_the_test_when_android_wrote_upright_over_the_turn(self):
        d = Said()
        d.sh = lambda c: (d.done.append(c), '0' if 'get' in c else '')[1]    # Android 16: no longer what the test asked
        for turned_to in (1, 0):    # a tablet's sideways is 0
            d.done, d.turned_to = [], turned_to
            self.assertTrue(self.package('turn-again-after-start').turned_wrong_after_start(d))
            self.assertEqual(d.done, [f'settings put system user_rotation {1 - turned_to}', f'settings put system user_rotation {turned_to}'])

    def test_first_page_look_again(self):
        d = Said()
        d.still = lambda: 'old page'
        d.until = lambda test, secs, what: d.done.append(f'until {what} {secs}')
        self.package('first-page-look-again').first_page_shown(d, lambda s: s == 'first')
        self.assertEqual(d.done, ['until the first page of a cleared app 30'])

    def test_the_first_page_is_waited_for_before_it_is_looked_at_again(self):
        d = Said()
        d.until = lambda test, secs, what: d.done.append('waited')
        d.still = lambda: d.done.append('looked again') or 'first'
        quirks.Quirks(quirks.chosen({})[0]).every(d, 'first_page_shown', lambda s: s == 'first')
        self.assertEqual(d.done, ['waited', 'looked again'])

    def test_picker_select_button(self):
        self.assertIn('SELECT', self.package('picker-select-button').picker_use_labels(Said()))

    def test_wifi_needs_root(self):
        d = Said()
        self.assertTrue(self.package('wifi-needs-root').wifi_refused(d, 'svc wifi disable'))
        self.assertEqual(d.done, ['su 0 svc wifi disable'])

    def test_asks_about_notifications(self):
        d, package = Said(), self.package('asks-about-notifications')
        d.pkg = 'an.app'
        self.assertFalse(package.asks_about_notifications(d))
        d.sh = lambda c: 'android.permission.POST_NOTIFICATIONS: granted=false, flags=[' if c == 'dumpsys package an.app' else ''
        self.assertTrue(package.asks_about_notifications(d))

    def test_write_over_without_dd(self):
        self.assertEqual(self.package('write-over-without-dd').write_over(Said(), 'WORDS', '$x'), 'printf WORDS 1<>$x')

    def test_battery_and_status_bar(self):
        self.assertTrue(self.package('battery-is-made-up').battery_is_made_up(Said()))
        self.assertEqual(self.package('status-bar-for-a-moment').other_app_for_a_moment(Said()), 3)

    def test_open_by_name_in_files(self):
        """Selected at first, then opened by another part of its name; and one that is never opened is said."""
        class Shown:
            def __init__(self, pkg, *labels): self.pkg, self.labels = pkg, labels
            def find(self, rx): return next((x for x in self.labels if re.search(rx, x)), None)
        name = types.SimpleNamespace(box=(100, 0, 200, 40), w=100, y=20)
        for opens, taps in ((180, [180]), (None, [180, 150, 180])):
            with self.subTest(opens):
                d = Said()
                d.taps, d.shown = [], Shown('com.android.documentsui', '1 selected')
                def touch(x, y): d.taps.append(x); d.shown = Shown('an.app') if x == opens else Shown('com.android.documentsui', '1 selected')
                def stop(why, s=None): raise RuntimeError(why)
                d.touch, d.stop, d.look, d.pause = touch, stop, lambda: d.shown, lambda s: None
                d.back = lambda: setattr(d, 'shown', Shown('com.android.documentsui'))
                d.reveal = lambda rx: (d.shown, name)
                d.until = lambda test, secs, what: d.shown if test(d.shown) else None
                open_it = self.package('open-by-name-in-files').file_tapped
                if opens: self.assertTrue(open_it(d, 'a.cbz'))
                else:
                    with self.assertRaisesRegex(RuntimeError, 'selects it, but does not open it'): open_it(d, 'a.cbz')
                self.assertEqual(d.taps, taps)

    def test_picker_show_internal_storage(self):
        ways = self.package('picker-show-internal-storage').picker_ways(Said(), lambda s: True, lambda s: None)
        self.assertEqual([w[0] for w in ways], ["the device's own storage hidden"])


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
    def test_a_new_core_that_would_leave_a_quirk_unasked_is_refused_and_the_run_goes_on(self):
        root = setup.copy()
        run = setup.run_py(root, 'slow', '-d', 'slow', wait=False)
        until(root, lambda told: events(told, 'begins'))
        droid = root / 'driver' / 'droid.py'
        text = droid.read_text(encoding='utf8')
        self.assertEqual(text.count("        self.quirks_every('woken')"), 1, 'the hook is not where this test takes it away')
        droid.write_text(text.replace("        self.quirks_every('woken')", '        pass'), encoding='utf8')
        code, said = setup.run_py(root, '--core')
        self.assertNotEqual(code, 0)
        self.assertIn('the quirk close-the-shade has woken, which this core never asks for', said)
        run.wait(180)
        told = points(root)
        self.assertEqual((events(told, 'carried on'), told[-1]['event']), ([], 'done'))

    def test_a_quirk_changed_during_a_run_counts_from_the_next_test_on(self):
        root = setup.copy()
        (root / 'quirks.yaml').write_text('quirks:\n  - when: {maker: google}\n    use: [hello]\n', encoding='utf8')
        (root / 'quirks' / 'hello.py').write_text('def greet(d): return "one"\n', encoding='utf8')
        run = setup.run_py(root, 'slow', 'quirky', '-d', 'fast', wait=False)
        until(root, lambda told: events(told, 'begins'))
        (root / 'quirks' / 'hello.py').write_text('def greet(d): return "two"\n', encoding='utf8')
        run.wait(120)
        told = points(root)
        self.assertEqual((root / 'out' / 'fast' / 'quirk-greet').read_text(encoding='utf8'), "'two'")
        first, second = [p['quirks']['hello'] for p in events(told, 'begins')]
        self.assertNotEqual(first, second)
        self.assertEqual([p['why'] for p in events(told, 'module')], [f'the quirk hello was changed: version {second} from now on'])
        self.assertEqual(told[-1]['result'], 'PASSED')
        record = json.loads((root / 'out' / 'manifest.json').read_text(encoding='utf8'))['devices']['fast']['changes']
        self.assertEqual([(c['quirk'], c['from'], c['to']) for c in record], [('hello', first, second)])

    def test_each_pretend_device_uses_the_quirks_of_its_traits(self):
        root = setup.copy()
        (root / 'quirks.yaml').write_text('quirks:\n  - when: {maker: motorola}\n    use: [hello]\n  - when: {android: <= 8}\n    use: [old]\n'
                                          '  - when: {emulator: true}\n    use: [hello-emulator]\n', encoding='utf8')
        (root / 'quirks' / 'hello.py').write_text('def greet(d): return "hello from a motorola"\n', encoding='utf8')
        (root / 'quirks' / 'old.py').write_text('def greet(d): return "hello from an old one"\n', encoding='utf8')
        (root / 'quirks' / 'hello-emulator.py').write_text('def greet(d): return None\n', encoding='utf8')
        code, said = setup.run_py(root, 'quirky', '-d', 'fast', 'slow', 'hang')
        self.assertEqual(code, 0, said)
        greeted = {name: (root / 'out' / name / 'quirk-greet').read_text(encoding='utf8') for name in ('fast', 'slow', 'hang')}
        self.assertEqual(greeted, {'fast': 'None', 'slow': "'hello from a motorola'", 'hang': "'hello from an old one'"})
        used = {p['device']: list(p['quirks']) for p in events(points(root), 'begins')}    # with the version of each
        self.assertEqual(used, {'fast': ['hello-emulator'], 'slow': ['hello'], 'hang': ['old', 'hello-emulator']})
        log = (root / 'out' / 'slow' / 'log.txt').read_text(encoding='utf8')
        self.assertIn('Android 10, motorola; quirks: hello', log)


if __name__ == '__main__': unittest.main()
