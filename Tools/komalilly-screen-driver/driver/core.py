# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The driver's own code (run.py, driver/ and parts/) for one run: a snapshot of it in out/core/ID, which the run and all its
devices' processes run from. On Windows each device's process reads the code anew whenever it starts, and they start
again during a run: without a snapshot a change saved meanwhile would reach some devices and not others. With it, the
files can be changed at any time; a run takes them when it is told so (run.py --core), or the next run does.

A snapshot is made in one go or not at all: copied into a folder of its own, checked in a program of its own (every
part of it is loaded there), and only then given its name, in one rename. A folder with that name is always whole."""
import hashlib
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

from . import disk
from . import home
from .home import HOME

HANDOVER = 86    # how a run ends that goes on with another core: its launcher starts that one (see run.py)
WHOLE = '.whole'    # in a snapshot, with its ID: put there last, before the folder gets its name
KEEP = 3    # older snapshots kept besides those in use, for a look at what an older run ran with
FILES = ('run.py',)
FOLDERS = ('driver', 'parts')    # the driver's code besides run.py
# not in the core (owner, 21 Dec): read from the driver's own folder whichever core runs, each changing by itself
# (the frame: copied once for each run, frame.py)
OUTSIDE_FILES = ('frame.py', 'gather_flags.py', 'association.yaml', 'quirks.yaml')
OUTSIDE_FOLDERS = ('actions', 'quirks', 'modules', 'running')


class CoreError(Exception):
    """No snapshot could be made of the code as it is now; says why, for people."""


def files(root=HOME):
    """The files that make up the core: run.py and the .py files of its folders (FOLDERS), as {their path inside it:
    their content}."""
    found = {**{name: root / name for name in FILES}, **{f'{folder}/{p.name}': p for folder in FOLDERS for p in sorted((root / folder).glob('*.py'))}}
    return {name: path.read_bytes() for name, path in found.items()}


def id_of(content):
    whole = hashlib.sha256()
    for name in sorted(content):
        whole.update(name.encode() + b'\0' + hashlib.sha256(content[name]).digest())
    return whole.hexdigest()[:12]


def steady(root=HOME, tries=4, files=files):
    """The core's files once they stay the same for a moment: one being saved just now would be copied half."""
    try: before = files(root)
    except OSError as e: raise CoreError(f"the driver's files can't be read: {e}") from e
    for _ in range(tries):
        time.sleep(.4)
        try: now = files(root)
        except OSError as e: raise CoreError(f"the driver's files can't be read: {e}") from e
        if now == before: return now
        before = now
    raise CoreError("the driver's files are being changed just now: try again once they are saved")


def folder(out, core): return Path(out, 'core', core)


def is_whole(place, core): return disk.read_text(place / WHOLE) == core


def snapshot(out, root=HOME, frame_in=None, running=None):
    """The ID of a snapshot of the core as it is now, made if there is none yet. Raises CoreError when the code can't
    be run: then nothing changes, and what runs goes on with what it has. frame_in: the folder
    of the frame it is to run with, when that is not the one in root. running: the folder of the run's own packages it
    is to run with, when those are not the driver's as they are now."""
    content = steady(root)
    core = id_of(content)
    final = folder(out, core)
    if is_whole(final, core): return core
    def check(part):
        why = trial(part, core, root, frame_in, running)
        return why and f'the driver as it is now can not run: {why}'
    make(final, core, content, check)
    return core


def running_snapshot(out, root=None, patience=120):
    """The folder of a copy of the run's own packages (running/) as they are now, in out/running/ID: whole, and checked
    with the core in root (the one this program runs in). Raises CoreError when they can't be used."""
    content = steady(HOME / home.RUNNING, files=home.running_files)
    version = home.running_id(content)
    final = Path(out, home.RUNNING, version).resolve()
    code = Path(root or Path(__file__).resolve().parent.parent)

    def check(place):
        env = {**os.environ, 'SCREEN_DRIVER_HOME': str(HOME), home.PLACE: str(place), 'PYTHONDONTWRITEBYTECODE': '1'}
        env.pop('SCREEN_DRIVER_CORE', None)
        said = "import sys; sys.path[:0] = sys.argv[1:]; from driver import home; home.running_check()"
        import frame
        why = in_order([sys.executable, '-c', said, str(code), str(Path(frame.__file__).resolve().parent)], env, 'running in order', place, HOME / home.RUNNING, patience)
        return why and f"the run's own packages (running/) as they are now can not be used: {why}"
    if is_whole(final, version):    # made before, perhaps for another core
        why = check(final)
        if why: raise CoreError(why)
    else: make(final, version, content, check)
    return final


def make(final, core, content, check):
    """Copies the files into the folder final, whole or not at all; check(folder) says why they can't be used, or ''."""
    part = final.with_name(f'.{core}.{os.getpid()}.{time.monotonic_ns()}')
    try:
        for name, raw in content.items(): disk.write(part / name, raw)
        why = check(part)
        if why: raise CoreError(why)
        disk.write(part / WHOLE, core)
        until = time.monotonic() + disk.PATIENCE
        while True:
            try: os.rename(part, final); break
            except OSError as e:
                if is_whole(final, core): break    # another program made the same one meanwhile: that one is used
                # Windows refuses while anything in it is open, as a virus scanner does with new files (22 Dec: a run
                # was not started for it): a moment later it goes
                if not isinstance(e, PermissionError) or time.monotonic() > until: raise
                time.sleep(.1)
    except OSError as e: raise CoreError(f'no snapshot of the driver could be made in {final.parent}: {e}') from e
    finally: shutil.rmtree(part, ignore_errors=True)


def trial(place, core, root=HOME, frame_in=None, running=None):
    """Loads every part of a snapshot in a program of its own, as a run would; why it can't, or ''."""
    env = {**os.environ, 'SCREEN_DRIVER_HOME': str(HOME), 'SCREEN_DRIVER_CORE': core, 'SCREEN_DRIVER_FRAME': str(frame_in or root), home.PLACE: str(running or ''), 'PYTHONDONTWRITEBYTECODE': '1'}
    return in_order([sys.executable, str(place / 'run.py'), '--core-check'], env, f'core in order: {core}', place, root, 120)


def in_order(command, env, says, place, root, patience):
    """Runs a check in a program of its own: '' when it says so, or what was wrong."""
    try:
        done = subprocess.run(command, env=env, cwd=str(HOME), capture_output=True, text=True, encoding='utf8', errors='replace', timeout=patience, stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired: return f'loading it took over {patience} seconds'
    except OSError as e: return str(e)
    if done.returncode == 0 and says in done.stdout: return ''
    # where the copy is says nothing to a person: the file is named as it is in the driver's folder
    said = [x.replace(str(place), str(root)) for x in (done.stdout + done.stderr).splitlines() if x.strip()]
    return ' | '.join(said[-4:])[:600] or f'it ended with {done.returncode}'


def check():
    """For --core-check, in the snapshot: every part loads, and it is what its name says. Exits with 0 only then."""
    import importlib
    root = Path(__file__).resolve().parent.parent
    frame = importlib.import_module('frame')
    asks = {'frame': frame.formats(root).get('frame', frame.FIRST)}    # its parts speak the same formats (frame.py)
    wrong = frame.differs(asks, frame.SPEAKS)
    if wrong: raise SystemExit(f'it asks for another frame than the one it is to run with ({wrong}): a new frame comes with a new run')
    for folder in FOLDERS:
        for name in sorted(p.stem for p in (root / folder).glob('*.py')):
            if name != '__init__': importlib.import_module(f'{folder}.{name}')
    home.running_check()    # it fits the run's own packages it is to run with
    quirks = importlib.import_module('parts.quirks')
    # the driver's quirks (not in the core: in its own folder) name only what there is, load, and are all asked for by
    # this core: a core that would leave one of them unasked is refused
    quirks.check(core=root)
    every = quirks.Quirks(sorted(p.stem for p in (quirks.root() / quirks.FOLDER).glob('*.py')))
    if every.said: raise SystemExit(' | '.join(every.said))
    importlib.import_module('parts.association').check()    # what the command line does is in order, too
    loaded_from = Path(sys.modules['driver'].__file__).resolve().parent.parent
    if loaded_from != root: raise SystemExit(f'it loaded the driver from {loaded_from}, not from {root}')
    core = id_of(files(root))
    if os.environ.get('SCREEN_DRIVER_CORE') not in ('', None, core): raise SystemExit(f'its files are {core}, not {os.environ["SCREEN_DRIVER_CORE"]}')
    print(f'core in order: {core}')


def tidy(out, keep):
    """Takes away older snapshots: never those in keep, nor the newest few. One still in use stays where Windows says so."""
    there = sorted((p for p in Path(out, 'core').glob('*') if p.is_dir() and not p.name.startswith('.')), key=lambda p: p.stat().st_mtime)
    for place in there[:-KEEP]:
        if place.name not in keep: shutil.rmtree(place, ignore_errors=True)
    sets = sorted((p for p in Path(out, home.RUNNING).glob('*') if p.is_dir() and not p.name.startswith('.')), key=lambda p: p.stat().st_mtime)
    for place in sets[:-KEEP]:
        if place.name not in keep: shutil.rmtree(place, ignore_errors=True)
    for part in [*Path(out, 'core').glob('.*'), *Path(out, home.RUNNING).glob('.*')]:    # left by a program that was killed while making one
        if part.is_dir() and time.time() - part.stat().st_mtime > 3600: shutil.rmtree(part, ignore_errors=True)


def watch_launcher():
    """In the run's own program: when the program that started it (the launcher, run.py in the driver's folder) is
    gone, the run is cut off, as it would be if it ran in that program itself. Its devices then stop and put back what
    their tests took away, and --resume goes on from there."""
    import importlib
    import threading
    pid = int(os.environ.get('SCREEN_DRIVER_LAUNCHER') or 0)
    if not pid: return

    def wait():
        if os.name == 'nt':
            import ctypes
            kernel = ctypes.WinDLL('kernel32', use_last_error=True)
            handle = kernel.OpenProcess(0x00100000, False, pid)    # SYNCHRONIZE: only to wait for its end
            if not handle:
                # 87: there is no such program any more. Anything else (no right to look): it is not watched, rather
                # than taken for gone
                if ctypes.get_last_error() != 87:
                    print(f'(the launcher, program {pid}, can not be watched: if it is closed, end this run by hand)', flush=True)
                    return
            else: kernel.WaitForSingleObject(handle, 0xFFFFFFFF)
        else:
            while os.getppid() == pid: time.sleep(2)
        try: print('the program that started this run is gone: the run is cut off (--resume goes on with it)', flush=True)
        except (OSError, ValueError): pass    # its window may have gone with it: the run ends all the same
        finally:
            try: importlib.import_module('frame').drop_starting()
            finally: os._exit(3)

    threading.Thread(target=wait, daemon=True).start()
