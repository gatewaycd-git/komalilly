# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Nothing private is in what a run writes down (driver/private.py). python -m unittest discover selftest"""
import os
import subprocess
import tempfile
import types
import unittest
from pathlib import Path
from unittest import mock

from driver import cases, droid, onward, private
from driver.lists import Job
from parts.tests import Test
from running.worker import Worker

WORD = 'open sesame 47%'


class Private(unittest.TestCase):
    def setUp(self):
        for p in (mock.patch.dict(private.known, clear=True), mock.patch.object(private, 'in_the_test', set()), mock.patch.dict(os.environ, {'DEMO_PASSWORD': 'from-outside'})):
            p.start(); self.addCleanup(p.stop)
        self.folder = Path(tempfile.mkdtemp(prefix='private-'))

    def device(self):
        d = object.__new__(droid.Dev)
        d.serial, d.pkg, d.out, d.checks, d.halt, d.test = 'emulator-5554', 'app.one', str(self.folder), [], None, None
        d.alive, d.lost, d.complaints, d.on_check = (lambda: None), (lambda: ''), (lambda: ''), (lambda c: None)
        d.picture = lambda: b''
        return d

    def test_values_named_like_a_password_and_those_typed_as_a_secret(self):
        private.know_values({'password': WORD, 'api key': 'k-1234', 'email': 'owner', 'book': 'Peter Rabbit', 'pin_token': 'abc'})
        said = private.hide(f'{WORD}, k-1234, owner, from-outside, Peter Rabbit, abc')
        self.assertEqual(said, '***, ***, ***, ***, Peter Rabbit, abc', 'three letters are in half of all words')
        self.assertNotIn('sesame', private.hide('open%ssesame%s47%%'), 'as adb gets it')

    def test_a_made_up_password_of_plain_words_in_the_test_itself(self):
        private.written([{'send sign-in': 'x', 'password': 'nothing'}, {'fill': 'Password', 'value': 'Rabbit47', 'secret': True}])
        for typed in ('nothing', 'Rabbit47', 'something'): private.know(typed)
        self.assertEqual(private.hide('nothing, Rabbit47, something'), 'nothing, ***, ***')

    def test_what_looks_private_wherever_it_comes_from(self):
        for text, fit in (
            ('Authorization: Basic ZGVtbzpkZW1v done', 'Authorization: Basic *** done'),
            ('"authorization": "Bearer ab.cd-12345678"', '"authorization": "Bearer ***"'),
            ('X-API-Key: 12ab, next', 'X-API-Key: ***, next'),
            ('Set-Cookie: SESSION=1; Path=/', 'Set-Cookie: ***'),
            ('GET https://me:word@server:25600/x', 'GET https://***@server:25600/x'),
            ('/open?page=2&access_token=77aa&x=1', '/open?page=2&access_token=***&x=1'),
            ('{"password": "a b", "name": "n"}', '{"password": "***", "name": "n"}'),
            ('signed in as some.one@example.org.', 'signed in as ***.')):
            self.assertEqual(private.hide(text), fit)
            self.assertEqual(private.hide(fit), fit, 'twice changes nothing more')
        for plain in ('basic settings are shown', 'Page 3 / 8 @ 200%', 'tap: Password', 'the key turns a page', 'https://server:25600/api/v1/books?page=2'):
            self.assertEqual(private.hide(plain), plain)

    def test_a_device_that_hangs_while_a_password_is_typed(self):
        with mock.patch.object(droid.subprocess, 'run', side_effect=subprocess.TimeoutExpired('adb', 90)), self.assertRaises(droid.Stuck) as e:
            self.device().sh(f"input text '{WORD}'")
        self.assertIn("""no answer to "shell input text '***'" in 90 s""", private.hide(e.exception))
        self.assertNotIn('sesame', str(e.exception))

    def test_a_check_its_reason_and_the_name_of_its_picture(self):
        private.know(WORD)
        d = self.device()
        with private.Log(self.folder / 'log.txt') as log, mock.patch('sys.stdout', log): d.check(f'see {WORD}', False, f'{WORD} is not there')
        c = d.checks[0]
        self.assertEqual((c['check'], c['why']), ('see ***', '*** is not there'))
        self.assertNotIn('sesame', c['picture'])
        self.assertEqual((self.folder / 'log.txt').read_text(encoding='utf8').strip(), 'FAIL see ***: *** is not there')

    def test_the_note_beside_a_picture(self):
        private.know(WORD)
        long = 'x' * 205 + WORD
        d = types.SimpleNamespace(pkg='app.one', project=types.SimpleNamespace(said={}), test=types.SimpleNamespace(told=[f'1. fill {WORD}'], values={'my_key': 'four'}),
                                  look=lambda: types.SimpleNamespace(nodes=[types.SimpleNamespace(label='y' * 95 + WORD, box=(0, 0, 1, 1))]),
                                  sh=lambda c: '7' if 'pidof' in c else f' W/app: {long}\n W/app: four')
        cases.keep(d, {'picture': str(self.folder / 'a.png')})
        said = (self.folder / 'a.png.txt').read_text(encoding='utf8')
        for part in ('open', 'sesame', 'four'): self.assertNotIn(part, said, 'nor a part that a cut line left of it')

    def test_a_real_device_goes_by_no_number_in_the_log(self):
        for serial in ('A1B2C3D4E5F6', 'adb-B1B2C3D4E5F6-xYz12._adb-tls-connect._tcp', 'emulator-5554'): private.know_serial(serial)
        self.assertEqual(private.hide('A1B2C3D4E5F6 and B1B2C3D4E5F6 and emulator-5554'), '(serial) and (serial) and emulator-5554')

    def test_a_secret_that_a_step_kept_is_named_but_not_told(self):
        test = self.folder / 'a.yaml'
        test.write_text('name: a\nsteps:\n  - make: it\n    save as: password\n  - make: it\n    save as: place\n', encoding='utf8')
        t = Test(Job(str(test)), types.SimpleNamespace(out=str(self.folder / 'phone'), check=None, expect=lambda *a: None, step_ends=None), {})
        made = iter((WORD, 'page 3'))
        with mock.patch('parts.tests.modules.find', return_value=lambda d, given: next(made)), mock.patch('builtins.print'): t.run_from(1)
        self.assertEqual(t.values['password'], WORD, 'the test itself goes on with it')
        told = private.for_others({'event': 'ends', 'why': f'not {WORD}', 'whole': {'kept': t.kept, 'checks': [{'why': WORD, 'picture': 'p.png'}]}})
        self.assertEqual(told, {'event': 'ends', 'why': 'not ***', 'whole': {'kept': {'place': 'page 3'}, 'not_kept': ['password'], 'checks': [{'why': '***', 'picture': 'p.png'}]}})

    def test_a_test_that_lacks_its_secret_begins_again(self):
        steps = ['one', 'two']
        had = {'app': '1', 'marks': onward.marks(steps), 'done': [1], 'kept': {'place': 'x'}}
        self.assertEqual(onward.stays(had, steps, '1')['done'], [1])
        self.assertIsNone(onward.stays({**had, 'not_kept': ['password']}, steps, '1'))
        w = object.__new__(Worker)
        w.so_far = {}
        w.keep({'event': 'begins', 'test': 'a', 'marks': had['marks'], 'app': '1'})
        w.keep({'event': 'step done', 'test': 'a', 'step': 1, 'kept': {}, 'not_kept': ['password'], 'took': {}})
        self.assertIsNone(onward.stays(w.so_far['a'], steps, '1'), 'also when its process was gone in the middle')


if __name__ == '__main__': unittest.main()
