# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Everything the driver writes goes through here, so that nobody ever reads half a file:

- write(): a whole file is written beside it first, put on the disk for good, and only then put in its place, in one
  step. A reader sees the old file or the new one, never a mix. When Windows refuses (someone has the file open just
  then) it is tried again for a while; it is never written into the open file instead.
- append(): one whole line in one write, under a lock, so that lines of two programs never run into each other.
- lock(): one program at a time. The lock belongs to the program that holds it: when that one ends, or is killed, the
  lock is free at once. Nothing to clean up, no time limit to guess.
- read_json(), lines(): what is there, or what was there before (.bak) when the file is damaged; only whole lines.

A file kept with backup=True keeps its last version as NAME.bak: a hard link, so it costs no copying."""
import contextlib
import json
import os
import time
from pathlib import Path

if os.name == 'nt': import msvcrt
else: import fcntl

PATIENCE = 10    # seconds a file that is in use is waited for, before writing it counts as failed


class Busy(OSError):
    """It could not be done in time: another program had the file, or its lock, all along."""


def _unique(path):
    """A name beside path that no other program or thread uses: same folder, so the last step is one rename."""
    return path.with_name(f'.{path.name}.{os.getpid()}.{time.monotonic_ns()}.part')


def _replace(source, target, until):
    """os.replace, tried again while Windows says the target is in use (a reader has it open just now)."""
    while True:
        try: return os.replace(source, target)
        except PermissionError:
            if time.monotonic() > until: raise
            time.sleep(.05)


def write(path, data, backup=False):
    """Puts data (text or bytes) in path, all of it or nothing. backup: the version before stays as path.bak."""
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = data.encode('utf8') if isinstance(data, str) else data
    part = _unique(path)
    until = time.monotonic() + PATIENCE
    try:
        with open(part, 'wb') as f:
            f.write(raw)
            f.flush()
            os.fsync(f.fileno())    # on the disk before it counts: after a power cut there is the old file or the new one
        if backup and path.exists(): _keep_before(path, until)
        _replace(part, path, until)
    except PermissionError as e:
        raise Busy(f'{path} could not be written: another program had it open for {PATIENCE} s ({e})') from e
    finally:
        with contextlib.suppress(OSError): part.unlink()


def _keep_before(path, until):
    """path.bak becomes what path is now, in one step: a second name for the same file, no copy."""
    link = _unique(path.with_name(path.name + '.bak'))
    try: os.link(path, link)
    except OSError: return    # a disk without hard links: no .bak, which only matters after damage
    try: _replace(link, path.with_name(path.name + '.bak'), until)
    finally:
        with contextlib.suppress(OSError): link.unlink()


def write_json(path, value, backup=False, **dump):
    write(path, json.dumps(value, ensure_ascii=False, **dump), backup)


@contextlib.contextmanager
def lock(path, patience=PATIENCE):
    """Holds path.lock: one program at a time in here. Raises Busy when another has held it for patience seconds."""
    path = Path(str(path) + '.lock')
    path.parent.mkdir(parents=True, exist_ok=True)
    f = open(path, 'a+b')    # never deleted: removing a lock file while another program waits for it lets two in
    try:
        until = time.monotonic() + patience
        while True:
            try:
                if os.name == 'nt':
                    f.seek(0)
                    msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
                else: fcntl.flock(f.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
                break
            except OSError:
                if time.monotonic() > until: raise Busy(f'{path} was held by another program for {patience} s') from None
                time.sleep(.02)
        try: yield
        finally:
            with contextlib.suppress(OSError):
                if os.name == 'nt':
                    f.seek(0)
                    msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)
                else: fcntl.flock(f.fileno(), fcntl.LOCK_UN)
    finally: f.close()    # also frees the lock, as the end of the program does


def append(path, line, locked=True):
    """Adds one line (without its end; it is added) in one write. locked: other programs may append to it too."""
    path = Path(path)
    raw = (line.rstrip('\n') + '\n').encode('utf8')
    with lock(path) if locked else contextlib.nullcontext():
        with open(path, 'ab') as f:
            f.write(raw)
            f.flush()
            os.fsync(f.fileno())


def append_json(path, value, locked=True): append(path, json.dumps(value, ensure_ascii=False), locked)


def read_text(path):
    """The file's text; None when there is none."""
    try: return Path(path).read_text(encoding='utf8')
    except (OSError, UnicodeDecodeError): return None


def read_json(path, default=None):
    """What the file says; what path.bak says when the file is missing or damaged; default when neither can be read."""
    for candidate in (Path(path), Path(str(path) + '.bak')):
        text = read_text(candidate)
        if text is None: continue
        try: return json.loads(text)
        except ValueError: continue
    return default


def lines(path):
    """Its whole lines: one that is only half written yet is left for the next look."""
    text = read_text(path)
    if not text: return []
    return [line[:-1] for line in text.splitlines(keepends=True) if line.endswith('\n')]


def json_lines(path):
    """Its whole lines that are JSON, in order: a damaged one (a cut-off run) is left out, the rest stays."""
    found = []
    for line in lines(path):
        try: found.append(json.loads(line))
        except ValueError: continue
    return found
