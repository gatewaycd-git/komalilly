# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/app.py pick_folder: access is allowed for the folder that was meant, and no other. python -m unittest discover selftest"""
import contextlib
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
        stop=stop,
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


if __name__ == '__main__': unittest.main()
