# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Device quirks (parts/quirks.py, quirks.yaml, quirks/; FRAME-PLAN.md section 6 and step 5): a device's traits read
from what it says of itself, the packages chosen by them, a hook done by the first package that has it and by the
core otherwise; what quirks.yaml says wrong is said and left out; on pretend devices that claim traits, each device
uses only its own. python -m unittest discover selftest"""
import importlib.util
import json
import tempfile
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
        self.assertEqual(quirks.traits(d), {'android': 8, 'maker': 'motorola', 'emulator': True})
        preview = Said('R5', **{'ro.build.version.release': 'Baklava', 'ro.build.version.sdk': '36', 'ro.boot.qemu': '1'})
        self.assertEqual(quirks.traits(preview), {'android': 16, 'maker': None, 'emulator': True})

    def test_a_device_that_can_not_say_has_unknown_traits_and_no_quirk(self):
        class Mute:
            serial = 'phone'
            def sh(self, command): raise OSError('gone')
        has = quirks.traits(Mute())
        self.assertEqual(has, {'android': None, 'maker': None, 'emulator': False})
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
        moved = ['picker-show-internal-storage', 'picker-allow-access-button', 'turn-again-after-start', 'screen-dump-tries',
                 'close-the-shade', 'first-page-look-again']
        for has in ({'android': None, 'maker': None, 'emulator': False}, {'android': 17, 'maker': 'google', 'emulator': True}):
            self.assertEqual(quirks.chosen(has)[0][-6:], moved)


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
        self.assertTrue(self.package('turn-again-after-start').turned_wrong_after_start(d))
        self.assertEqual(d.done, ['settings get system user_rotation', 'settings put system user_rotation 0', 'settings put system user_rotation 1'])

    def test_first_page_look_again(self):
        d = Said()
        d.still = lambda: 'old page'
        d.until = lambda test, secs, what: d.done.append(f'until {what} {secs}')
        self.package('first-page-look-again').first_page_shown(d, lambda s: s == 'first')
        self.assertEqual(d.done, ['until the first page of a cleared app 30'])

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
