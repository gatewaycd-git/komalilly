# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""driver/disk.py under the conditions it is there for: readers racing a writer, a file held open by a reader, many
programs appending at once, a lock holder that is killed. python -m unittest discover selftest"""
import json
import multiprocessing
import os
import tempfile
import threading
import time
import unittest
from pathlib import Path

from driver import disk

BIG = 200_000    # big enough that a write takes several steps on the disk


def keep_writing(path, until):
    """Writes two different whole files, over and over."""
    n = 0
    while time.time() < until:
        disk.write(path, json.dumps({'n': n, 'fill': ('ab'[n % 2]) * BIG}))
        n += 1


def keep_reading(path, until, bad):
    """Reads the file over and over; counts what was not one whole version."""
    while time.time() < until:
        text = disk.read_text(path)
        if text is None: continue    # only before the first write
        try:
            got = json.loads(text)
            if len(got['fill']) != BIG or len(set(got['fill'])) != 1: bad.value += 1
        except ValueError: bad.value += 1


def append_many(path, who, count):
    for i in range(count): disk.append(path, json.dumps({'who': who, 'i': i, 'fill': 'x' * 2000}))


def hold_lock(path, ready):
    with disk.lock(path):
        ready.set()
        time.sleep(60)


class Disk(unittest.TestCase):
    def setUp(self):
        self.folder = Path(tempfile.mkdtemp(prefix='disk-test-'))

    def test_readers_only_ever_see_a_whole_version(self):
        path, until = self.folder / 'state.json', time.time() + 4
        bad = multiprocessing.Value('i', 0)
        readers = [multiprocessing.Process(target=keep_reading, args=(path, until, bad)) for _ in range(3)]
        for r in readers: r.start()
        keep_writing(path, until)
        for r in readers: r.join(10)
        self.assertEqual(bad.value, 0, 'a reader saw half a file')
        self.assertEqual([p.name for p in self.folder.iterdir()], ['state.json'], 'a part file was left behind')

    def test_a_file_a_reader_holds_open_is_written_once_it_is_free(self):
        path = self.folder / 'todo.json'
        disk.write(path, 'old')
        f = open(path, 'rb')    # as a reader on Windows has it: renaming over it is refused meanwhile
        threading.Timer(.6, f.close).start()
        began = time.monotonic()
        disk.write(path, 'new')
        self.assertEqual(path.read_text(), 'new')
        if os.name == 'nt': self.assertGreater(time.monotonic() - began, .5, 'it should have waited for the reader')

    @unittest.skipUnless(os.name == 'nt', 'only Windows refuses to rename over an open file')
    def test_a_file_held_too_long_fails_plainly_and_stays_as_it_was(self):
        path = self.folder / 'todo.json'
        disk.write(path, 'old')
        was, disk.PATIENCE = disk.PATIENCE, .3
        try:
            with open(path, 'rb'):
                with self.assertRaises(disk.Busy): disk.write(path, 'new')
        finally: disk.PATIENCE = was
        self.assertEqual(path.read_text(), 'old')
        self.assertEqual(sorted(p.name for p in self.folder.iterdir()), ['todo.json'], 'a part file was left behind')

    def test_backup_keeps_the_version_before_and_is_read_when_the_file_is_damaged(self):
        path = self.folder / 'results.json'
        disk.write_json(path, {'v': 1}, backup=True)
        disk.write_json(path, {'v': 2}, backup=True)
        self.assertEqual(json.loads(Path(str(path) + '.bak').read_text()), {'v': 1})
        path.write_text('{"v": 3, "cut off')    # as a crash or a person's editor could leave it
        self.assertEqual(disk.read_json(path), {'v': 1})
        path.unlink()
        self.assertEqual(disk.read_json(path), {'v': 1})
        self.assertEqual(disk.read_json(self.folder / 'none.json', 'default'), 'default')

    def test_lines_of_many_programs_never_run_into_each_other(self):
        path, count = self.folder / 'fixed.jsonl', 150
        workers = [multiprocessing.Process(target=append_many, args=(path, w, count)) for w in range(8)]
        for w in workers: w.start()
        for w in workers: w.join(60)
        got = disk.json_lines(path)
        self.assertEqual(len(got), 8 * count, 'lines were lost or broken')
        for w in range(8): self.assertEqual([x['i'] for x in got if x['who'] == w], list(range(count)))

    def test_half_a_line_waits_for_the_next_look(self):
        path = self.folder / 'points.jsonl'
        path.write_bytes(b'{"a": 1}\n{"b": 2}\n{"c": ')
        self.assertEqual(disk.json_lines(path), [{'a': 1}, {'b': 2}])
        path.write_bytes(b'{"a": 1}\nnot json\n{"c": 3}\n')
        self.assertEqual(disk.json_lines(path), [{'a': 1}, {'c': 3}])

    def test_a_lock_is_free_the_moment_its_holder_is_killed(self):
        path = self.folder / 'modules-tried.json'
        ready = multiprocessing.Event()
        holder = multiprocessing.Process(target=hold_lock, args=(path, ready))
        holder.start()
        self.assertTrue(ready.wait(30))
        with self.assertRaises(disk.Busy):
            with disk.lock(path, patience=.3): pass
        holder.kill(); holder.join(10)
        began = time.monotonic()
        with disk.lock(path, patience=5): pass
        self.assertLess(time.monotonic() - began, 1, 'the lock of a killed program should be free at once')

    def test_threads_of_one_program_take_turns_too(self):
        path, inside, most = self.folder / 'x', [0], [0]

        def work():
            for _ in range(30):
                with disk.lock(path):
                    inside[0] += 1
                    most[0] = max(most[0], inside[0])
                    time.sleep(.001)
                    inside[0] -= 1
        threads = [threading.Thread(target=work) for _ in range(4)]
        for t in threads: t.start()
        for t in threads: t.join()
        self.assertEqual(most[0], 1)


if __name__ == '__main__': unittest.main()
