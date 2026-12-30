# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/app.py pick_folder: access is allowed for the folder that was meant, and no other. python -m unittest discover selftest"""
import contextlib
import re
import types
import unittest
from unittest import mock

from driver import app
from driver.droid import Stuck


def named(*labels): return types.SimpleNamespace(nodes=[types.SimpleNamespace(label=label, x=10 * i, y=i) for i, label in enumerate(labels)])


def picked(*screens):
    """What is tapped and touched when the picker, on its way to Shelf/Comics, asks for access with these screens."""
    done, screens = [], list(screens)

    def stop(why): done.append(('stop', why)); raise Stuck(why)

    dev = types.SimpleNamespace(
        sh=lambda _: '', card=None, anywhere=[], pkg='app.test', quirks_every=lambda *_: [],
        still=lambda: screens.pop(0), tap=lambda rx: done.append(('tap', rx)), touch=lambda x, y: done.append(('touch', x, y)),
        stop=stop, back=lambda: None,
        go=lambda _, ways: next(way for name, _, way in ways if name == 'access is asked')())
    with mock.patch('time.sleep'), contextlib.suppress(Stuck): app.App.pick_folder(dev, 'Shelf', 'Comics')
    return done


class Access(unittest.TestCase):
    ALLOW = ('tap', '^(ALLOW|Allow)$')

    def test_the_folder_that_was_meant(self):
        self.assertEqual([self.ALLOW], picked(named('Allow Komalilly to access files in Comics?', 'Cancel', 'Allow')))

    def test_a_question_that_names_none(self):
        self.assertEqual([self.ALLOW], picked(named('Allow access?', 'Allow')))

    def test_the_folder_above_it(self):
        done = picked(named('Allow Komalilly to access files in Shelf?', 'Cancel', 'Allow'), named('Shelf', 'Comics', 'Use this folder'))
        self.assertIn('Cancel', done[0][1])
        self.assertEqual(('touch', 10, 1), done[1])
        self.assertNotIn(self.ALLOW, done)

    def test_and_then_it_is_nowhere(self):
        done = picked(named('Allow Komalilly to access files in Shelf?', 'Cancel'), named('Shelf'))
        self.assertEqual('stop', done[1][0])


class Covered(unittest.TestCase):
    def ways(self, *labels):
        """What the picker does first on a screen with these labels, on its way to Shelf/Comics."""
        nodes = [types.SimpleNamespace(label=label, x=0, y=i, w=9, cls='TextView') for i, label in enumerate(labels)]
        s = types.SimpleNamespace(nodes=nodes, pkg='com.android.documentsui', H=1000, W=500, find=lambda rx: next((n for n in nodes if re.search(rx, n.label)), None))
        first = []
        dev = types.SimpleNamespace(sh=lambda _: '', card=None, anywhere=[], pkg='app.test', quirks_every=lambda *_: [], back=None,
                                    go=lambda _, ways: first.append(next(name for name, seen, _ in ways if seen(s))))
        app.App.pick_folder(dev, 'Shelf', 'Comics')
        return first[0]

    def test_a_menu_over_the_folder_is_closed_first(self):
        self.assertEqual('the menu of places over that folder', self.ways('Show roots', 'Shelf', 'Comics', 'ALLOW ACCESS TO "COMICS"', 'Open from', 'Downloads'))

    def test_without_the_menu_the_folder_is_used(self):
        self.assertEqual('that folder', self.ways('Show roots', 'Shelf', 'Comics', 'ALLOW ACCESS TO "COMICS"'))

    def test_on_a_wide_screen_the_places_are_beside_it(self):
        self.assertEqual('that folder', self.ways('Shelf', 'Comics', 'USE THIS FOLDER', 'Open from', 'Downloads'))


if __name__ == '__main__': unittest.main()
