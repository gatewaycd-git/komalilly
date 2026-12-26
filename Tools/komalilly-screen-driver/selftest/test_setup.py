# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Setting up (INVENTORY.md, sections 1 and 10): --setup, --new, --brief, -p and --app, on a pretend copy of the
driver (selftest/pretend). And a device named after its own serial is still known (21 Dec: --setup wrote such devices
down a second time, and devices.yaml was out of order for every command after it). python -m unittest discover selftest"""
import json
import unittest
from pathlib import Path

from selftest.pretend import setup


class Setup(unittest.TestCase):
    def setUp(self):
        self.root = setup.copy()

    def run_py(self, *args): return setup.run_py(self.root, *args)

    def test_setup_writes_down_only_what_is_not_there_and_the_file_stays_in_order(self):
        before = (self.root / 'devices.yaml').read_text(encoding='utf8')
        code, said = self.run_py('--setup')
        self.assertEqual(code, 0, said)
        self.assertEqual((self.root / 'devices.yaml').read_text(encoding='utf8'), before)    # all three are named after their serials
        self.assertNotIn('not in the file yet', said)
        self.assertIn('gone: not connected', said)
        code, said = self.run_py('slow', '--check')
        self.assertEqual(code, 0, said)

    def test_setup_writes_down_a_device_that_is_not_there_yet(self):
        (self.root / 'devices.yaml').write_text('devices:\n  fast: {serial: fast}\n', encoding='utf8')
        code, said = self.run_py('--setup')
        self.assertEqual(code, 0, said)
        text = (self.root / 'devices.yaml').read_text(encoding='utf8')
        self.assertEqual((text.count("serial: 'slow'"), text.count("serial: 'hang'"), text.count('serial: fast')), (1, 1, 1))
        code, said = self.run_py('--setup')    # a second time adds nothing
        self.assertEqual((self.root / 'devices.yaml').read_text(encoding='utf8'), text)

    def test_new_makes_a_project_to_start_from(self):
        code, said = self.run_py('--new', str(self.root / 'brand-new'))
        self.assertEqual(code, 0, said)
        self.assertTrue((self.root / 'brand-new' / 'project.yaml').exists())
        self.assertTrue((self.root / 'brand-new' / 'tests' / 'first.yaml').exists())

    def test_brief_names_the_projects_tests(self):
        code, said = self.run_py('--brief')
        self.assertEqual(code, 0, said)
        for test in ('flaky', 'slow', 'hang'): self.assertIn(test, said)

    def test_a_project_that_is_not_there_is_said(self):
        code, said = self.run_py('-p', 'nowhere', 'slow', '--check')
        self.assertNotEqual(code, 0)
        self.assertIn('there is no project.yaml in', said)

    def test_app_is_the_one_tested(self):
        code, said = self.run_py('slow', '-d', 'fast', '--app', 'com.other')
        self.assertEqual(code, 0, said)
        first = json.loads(Path(self.root, 'out', 'points.jsonl').read_text(encoding='utf8').splitlines()[0])
        self.assertEqual(first['options']['app'], 'com.other')

    def test_the_pages_of_the_map_are_opened_as_a_test_would(self):
        # 26 Dec: it still took Job and Test from run.py, which has neither since it was split; every page "can't be opened"
        from unittest import mock
        from driver import sanity
        its, out = mock.MagicMock(file='project.yaml'), Path(self.root, 'out')
        with mock.patch.object(sanity.project, 'Project', return_value=its), mock.patch('parts.tests.Test') as test, \
                mock.patch.object(sanity, 'look_over', return_value=({'Home'}, [], set(), [])):
            its.app.return_value.crashes.return_value = []
            found = sanity.on_device('.', {'Home': ['start point']}, 'app', 'serial', 'phone', out)
        self.assertEqual(found['Home']['words'], {'Home'}, found)
        test.return_value.run.assert_called_once_with(['start point'])

    def test_sanity_without_a_device_finds_words_the_app_does_not_have(self):
        own = self.root / 'projects' / 'pretend'
        (own / 'strings.xml').write_text('<resources>\n  <string name="a">Open settings</string>\n  <string name="b">Library %1$s</string>\n</resources>\n', encoding='utf8')
        (own / 'project.yaml').write_text((own / 'project.yaml').read_text(encoding='utf8') + 'texts:\n  - strings.xml\n', encoding='utf8')
        (own / 'tests' / 'words.yaml').write_text('name: words\nsteps:\n  - tap: Open settings\n  - see: ~Library\n  - tap: Nowhere at all\n', encoding='utf8')
        code, said = self.run_py('--sanity')
        self.assertEqual(code, 1)
        self.assertIn('3 labels of the tests compared with the words of the app: 1 to look at', said)
        self.assertIn('"Nowhere at all" is nowhere in the app', said)
        self.assertNotIn('"Open settings" is nowhere', said)


if __name__ == '__main__': unittest.main()
