# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""running/runner.py cut_off: which tests a change of the core stopped. python -m unittest discover selftest"""
import types
import unittest

from running.runner import cut_off


def device(name, at, *tests): return types.SimpleNamespace(name=name, at=at, result={'tests': [{'name': t, 'stopped': stopped} for t, stopped in tests]})


class CutOff(unittest.TestCase):
    def test_a_stopped_one(self):
        self.assertEqual({'phone': 'reader'}, cut_off([device('phone', None, ('home', False), ('reader', True))], {'phone': 'reader'}))

    def test_one_that_ended_in_that_moment(self):
        self.assertEqual({}, cut_off([device('phone', None, ('home', False), ('reader', False))], {'phone': 'reader'}))

    def test_one_that_is_still_in_it(self):
        self.assertEqual({'phone': 'reader'}, cut_off([device('phone', 'reader', ('reader', False))], {'phone': 'reader'}))

    def test_one_that_was_done_again_and_stopped(self):
        self.assertEqual({'phone': 'reader'}, cut_off([device('phone', None, ('reader', False), ('reader', True))], {'phone': 'reader'}))

    def test_one_without_an_end(self):
        self.assertEqual({'phone': 'reader'}, cut_off([device('phone', None)], {'phone': 'reader'}))


if __name__ == '__main__': unittest.main()
