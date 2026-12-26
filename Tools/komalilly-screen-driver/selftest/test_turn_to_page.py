# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Komalilly's step "turn to page" on a pretend book: it comes to the page, one at a time or two side by side."""
import contextlib
import importlib.util
import io
import unittest
from unittest import mock

from driver.home import HOME

ONE = [f'{n} / 8' for n in range(1, 9)]
TWO = ['1 / 8', '2 / 8', *(f'{n}-{n + 1} / 8' for n in range(2, 8))]    # as in a printed book, on by one


def load():
    spec = importlib.util.spec_from_file_location('reader_under_test', HOME / 'projects/komalilly/modules/reader.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class TurnToPage(unittest.TestCase):
    def come_to(self, book, at, page, way=1):
        """Where it is in the end. way: -1 for a series read right to left, where a tap on the right goes back."""
        reader, place = load(), [at]
        def go_on(d, n=1): place[0] = max(0, min(len(book) - 1, place[0] + way * n))
        with mock.patch.object(reader, 'go_on', go_on), mock.patch.object(reader, 'page_now', lambda d: book[place[0]]), \
                contextlib.redirect_stdout(io.StringIO()):
            reader.go_to(mock.Mock(stop=mock.Mock(side_effect=AssertionError)), page)
        return book[place[0]]

    def test_back_to_the_cover_from_anywhere(self):
        # 26 Dec: from 2-3 one tap back is page 2 alone, which looked like no way nearer to page 1
        for book in (ONE, TWO):
            for at in range(len(book)):
                for way in (1, -1): self.assertEqual(self.come_to(book, at, 1, way), '1 / 8', f'from {book[at]}, {way}')

    def test_to_a_page_further_on(self):
        for at in range(len(ONE)): self.assertEqual(self.come_to(ONE, at, 5), '5 / 8')
        for at in range(len(TWO)): self.assertIn('5', self.come_to(TWO, at, 5))


if __name__ == '__main__': unittest.main()
