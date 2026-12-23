# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What came of each check before (INVENTORY.md, section 7): the first guess at why one doesn't pass now, how long a
step mostly takes, and what went unusually slow. python -m unittest discover selftest"""
import json
import tempfile
import unittest
from pathlib import Path

from running import history


def row(result, device='phone', app='1.0 build a', mark='m1', tool='t1', test='reading', check='the page opens', took=None, on='2026-12-20 10:00'):
    r = {'on': on, 'test': test, 'check': check, 'device': device, 'result': result, 'app': app, 'mark': mark, 'tool': tool}
    if took is not None: r['took'] = took
    return r


class Guess(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp(prefix='history-out-'))

    def kept(self, *rows):
        (self.out / history.FILE).write_text(''.join(json.dumps(r) + '\n' for r in rows), encoding='utf8')
        return history.guess(self.out, 'reading', 'the page opens', 'phone')

    def test_nothing_to_go_by(self):
        self.assertEqual(self.kept(), '')
        self.assertEqual(self.kept(row('FAIL'), row('PASS')), '')    # it passes now

    def test_the_same_app_and_test_passed_before_comes_and_goes(self):
        self.assertEqual(self.kept(row('PASS'), row('FAIL')),
                         'comes and goes: the same app and test passed 1 of 2 times on phone: timing, or what an earlier test left')

    def test_what_changed_since_it_last_passed(self):
        said = self.kept(row('PASS', app='0.9 build z', mark='m0'), row('FAIL'))
        self.assertEqual(said, 'passed on phone on 2026-12-20 10:00; changed since: the app and this test')

    def test_only_this_device(self):
        said = self.kept(row('PASS', device='tablet'), row('FAIL'))
        self.assertEqual(said, 'only phone: the same app and test pass on tablet: its size, its Android version or its state')

    def test_never_passed_anywhere(self):
        self.assertEqual(self.kept(row('FAIL'), row('FAIL', device='tablet')), 'never passed on any device yet: look at the test first')

    def test_the_build_counts_not_when_it_was_installed(self):
        said = self.kept(row('PASS', app='1.0 2026-12-19 build a'), row('FAIL', app='1.0 2026-12-20 build a'))
        self.assertTrue(said.startswith('comes and goes'), said)


class Times(unittest.TestCase):
    def test_usual_needs_three_runs_of_a_step(self):
        out = Path(tempfile.mkdtemp(prefix='history-out-'))
        rows = [row('PASS', check=history.GOT_ON, took={'1. open': s, '2. read': 4}) for s in (2, 3)]
        (out / history.FILE).write_text(''.join(json.dumps(r) + '\n' for r in rows), encoding='utf8')
        self.assertEqual(history.usual(out, 'reading'), {})
        rows.append(row('PASS', check=history.GOT_ON, took={'1. open': 10, '2. read': 4}))
        (out / history.FILE).write_text(''.join(json.dumps(r) + '\n' for r in rows), encoding='utf8')
        self.assertEqual(history.usual(out, 'reading'), {'1. open': 3, '2. read': 4})

    def test_slow_is_three_times_as_long_and_20_s_more(self):
        before = [row('PASS', took={'1. open': 5}) for _ in range(3)]
        self.assertEqual(history.slower(before, row('PASS', took={'1. open': 24})), [])    # three times, but not 20 s more
        self.assertEqual(history.slower(before, row('PASS', took={'1. open': 26})), ['slow on phone: reading step 1. open took 26 s, mostly 5 s'])

    def test_another_version_of_the_test_is_not_compared(self):
        before = [row('PASS', took={'1. open': 5}, mark='old') for _ in range(3)]
        self.assertEqual(history.slower(before, row('PASS', took={'1. open': 60})), [])


if __name__ == '__main__': unittest.main()
