# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Device quirks (parts/quirks.py, quirks.yaml, quirks/; FRAME-PLAN.md section 6 and step 5): a device's traits read
from what it says of itself, the packages chosen by them, a hook done by the first package that has it and by the
core otherwise; what quirks.yaml says wrong is said and left out; on pretend devices that claim traits, each device
uses only its own. python -m unittest discover selftest"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

from driver.home import HOME
from parts import quirks
from selftest.pretend import setup
from selftest.test_pretend import QUICK, events, points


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
        self.assertEqual(quirks.chosen(has)[0], [])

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


@unittest.skipIf(QUICK, 'SELFTEST_QUICK=1: whole runs left out')
class Runs(unittest.TestCase):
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
        used = {p['device']: p['quirks'] for p in events(points(root), 'begins')}
        self.assertEqual(used, {'fast': ['hello-emulator'], 'slow': ['hello'], 'hang': ['old', 'hello-emulator']})
        log = (root / 'out' / 'slow' / 'log.txt').read_text(encoding='utf8')
        self.assertIn('Android 10, motorola; quirks: hello', log)


if __name__ == '__main__': unittest.main()
