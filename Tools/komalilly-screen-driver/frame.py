# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The frame (FRAME-PLAN.md, section 1): it loads the driver's parts in the version a run is to use, and keeps every
version it was given, so that going back is one line; and it starts the run, and each device's process, in the core
(driver/core.py) it is to use. It is small and plain on purpose: it can only change when the run starts again, while a
part, or the core, can change during a run. So it is not in the core (owner, 21 Dec): a run copies it once, as it
starts (out/frame/ID/frame.py), and every program of that run uses that copy, whichever core it runs in.

What a run uses is written in its folder, in versions.yaml ("the manifest" of the plan; manifest.json is something
else: what ran where, as it happened):

    parts:
      tests: 3f2a9c1b0d4e     # the version of parts/tests.py to use, kept as parts/tests/3f2a9c1b0d4e.py in out
    trials:
      phone: 20528ac98d1a     # this device tries that core, with that core's own parts (run.py --core -d phone)

A part that isn't named there is used as it is in the run's code. Which parts can change during a run, and when:

    tests     at each test's start, on each device
    device    when a device's process starts (at the start, after a fix, after a restart)

The others are as they are in the run's code until it is started again. A version that can't be loaded is refused,
in plain words, and the version in use goes on.

Checks between the parts (FRAME-PLAN.md, step 4): what two parts hand each other is in a format, and each part says
which version of each format it speaks, as SPEAKS = {'told': 1, ...} near its top. The formats:

    told      the lines a command (--fixed, --add, --core...) writes for a run that is going on, in fixed.jsonl
    points    what a run and its devices write down and read back, in points.jsonl
    tests     what the device part hands the tests part (run_test), and gets back
    device    what the run hands a device's process as it starts it (Worker.start), also one in a core on trial
    frame     what the parts ask of the frame itself

A version of a part that speaks another version of a format than the run's code is refused before it is loaded: it
would misread what the others hand it. SPEAKS is read from the file, not run, so a part that can't even load is
still said plainly. A part that says nothing speaks each format as it was on 21 December 2026: version 1."""
import ast
import hashlib
import importlib
import importlib.util
import os
import pickle
import subprocess
import sys
import threading
import time
from pathlib import Path

import yaml

# nothing of the driver up here: a device's process is told only in device_process() which core it runs in

SPEAKS = {'frame': 1}    # what a core may ask of this frame; checked with the core (driver/core.py check)
COPY = 'frame'    # in out: the copy a run uses, ID/frame.py
SWAP = 'core/swap.json'    # in out: the one core swap in flight (see begin_swap())
UNTOLD = 180    # seconds a swap may be written down without the run having heard of it: then its command was cut off
VERSIONS = 'versions.yaml'    # in out: which version of each part a run uses
STORE = 'parts'    # in out: every version a run was given, PART/ID.py
SWAPS = ('tests', 'device')    # the parts that can change during a run (see above)

FIRST = 1    # the version of a format that a part saying nothing speaks: as it was before parts said so

_trial = False    # whether this program is a device's that tries a core: it uses that core's own parts
_out = None    # the run's folder: where versions.yaml and the kept versions are
_seen = None    # versions.yaml as it was read last: (its time, what it says)
_loaded = {}    # (part, version) -> its module, once loaded
_using = {}    # part -> the version in use here
said = []    # what the frame had to say (a version refused...), for whoever asks; printed as well


def use(out):
    """The run whose versions this program uses. Each program of a run says so once: the run's, and each device's."""
    global _out, _seen
    _out, _seen = Path(out), None


def id_of(content):
    return hashlib.sha256(content).hexdigest()[:12]


def code_root():
    """Where the code this program runs in is: its core's snapshot, or the driver's folder."""
    return Path(importlib.import_module('driver').__file__).resolve().parent.parent


def code_of(part, root=None):
    """The part's file as the run's code has it: in the snapshot it runs from, or in the driver's folder."""
    return Path(root or code_root()) / 'parts' / f'{part}.py'


def keep(out, part, root=None):
    """Keeps the part as it is now (in root, or in the run's code) among the versions of the run in out; its ID. The
    file is there whole or not at all, and the same code is kept once."""
    from driver import disk
    content = code_of(part, root).read_bytes()
    version = id_of(content)
    path = Path(out, STORE, part, f'{version}.py')
    if not path.exists() or path.read_bytes() != content: disk.write(path, content)
    return version


def start(out, root=None):
    """At the start of a run (or when it goes on in new code): every part that can change is kept, and versions.yaml
    names the versions in the run's code. What an earlier run named there is not taken over."""
    use(out)
    versions = {part: keep(out, part, root) for part in SWAPS}
    write(out, versions)
    for part, version in versions.items(): _using[part] = version
    return versions


def write(out, versions, trials=None):
    from driver import disk
    disk.write(Path(out, VERSIONS), '# which version of each part this run uses: see frame.py. A version is kept in parts/PART/ID.py\n'
               + yaml.safe_dump({'parts': dict(versions), **({'trials': dict(trials)} if trials else {})}, sort_keys=True))


def trials(out, those):
    """Writes down which devices try which core, {name: core}, beside the parts, which stay as they are named."""
    write(out, named(), those)


def named():
    """{part: version} as versions.yaml says now; read again only when it was changed. Nothing when there is no run, no
    file, or a file that can't be read just now (then what was read last counts, and it is said once)."""
    global _seen
    if _out is None or _trial: return {}
    path = Path(_out, VERSIONS)
    try: at = path.stat().st_mtime_ns
    except OSError: return _seen[1] if _seen else {}
    if _seen and _seen[0] == at: return _seen[1]
    try:
        found = (yaml.safe_load(path.read_text(encoding='utf8')) or {}).get('parts') or {}
        if not isinstance(found, dict): raise ValueError('"parts" is not a list of names and versions')
        found = {str(k): str(v) for k, v in found.items()}
    except (OSError, ValueError, yaml.YAMLError, AttributeError) as e:
        tell(f'{path} can not be read ({type(e).__name__}: {e}): the versions in use go on')
        found = _seen[1] if _seen else {}
    _seen = at, found
    return found


def part(name):
    """The module of a part, in the version the run is to use now. For a part that can't change during a run, and
    without a run or a version named, the one in the run's code."""
    if name not in SWAPS: return importlib.import_module(f'parts.{name}')
    version = named().get(name)
    if not version: return current(name)
    if (name, version) not in _loaded:
        try: load(name, version)
        except Exception as e:    # its own mistake, a file that isn't there: what is used goes on
            _loaded[name, version] = None    # said once: versions.yaml has to name another one
            was = _using.get(name)
            tell(f'the {name} part {version} can not be used ({type(e).__name__}: {e}): '
                 + (f'version {was} goes on' if was else "the run's own goes on"))
    if _loaded[name, version] is None: return current(name)
    _using[name] = version
    return _loaded[name, version]


def current(name):
    """The version in use here: the last one taken, or the run's own."""
    return _loaded.get((name, _using.get(name))) or own(name)


def own(name):
    """The part as it is in the run's code."""
    module = importlib.import_module(f'parts.{name}')
    _loaded.setdefault((name, id_of(Path(module.__file__).read_bytes())), module)
    return module


def speaks(path):
    """{format: version} a part's file (or its content) says it speaks (SPEAKS near its top), read without running it."""
    for node in (ast.parse(path) if isinstance(path, bytes) else ast.parse(Path(path).read_bytes(), str(path))).body:
        if isinstance(node, ast.Assign) and any(getattr(t, 'id', '') == 'SPEAKS' for t in node.targets):
            found = ast.literal_eval(node.value)
            if not isinstance(found, dict) or not all(isinstance(k, str) and isinstance(v, int) for k, v in found.items()):
                raise ValueError('its SPEAKS is not written as {"told": 1, ...}')
            return found
    return {}


def formats(root=None):
    """{format: version} the code in root (or the run's code) speaks; raises ValueError when two of its parts don't
    speak the same version of a format: such a core is refused (driver/core.py check)."""
    found, by = {}, {}
    for path in sorted((Path(root or code_root()) / 'parts').glob('*.py')):
        for kind, v in speaks(path).items():
            if found.setdefault(kind, v) != v:
                raise ValueError(f'parts/{path.name} speaks {kind} {v}, parts/{by[kind]} speaks {kind} {found[kind]}')
            by.setdefault(kind, path.name)
    return found


def differs(theirs, ours):
    """What two sets of formats don't agree on, in words: '' when they agree. A format one side doesn't name is FIRST."""
    return '; '.join(f'{kind} {theirs.get(kind, FIRST)} against {ours.get(kind, FIRST)}' for kind in sorted({*theirs, *ours})
                     if theirs.get(kind, FIRST) != ours.get(kind, FIRST))


def load(name, version):
    """Loads a kept version of a part, as a module of its own: the run's own stays where it is. It may use the driver
    (driver/) and the frame; another part only through part(). One that speaks other formats than the run is refused."""
    path = Path(_out, STORE, name, f'{version}.py')
    if not path.exists(): raise FileNotFoundError(f'there is no {path}')
    if id_of(path.read_bytes()) != version: raise ValueError(f'{path} is not what its name says')
    wrong = differs(speaks(path), speaks(code_of(name)))
    if wrong: raise ValueError(f'it speaks other formats than the run ({wrong}, its against the run\'s)')
    spec = importlib.util.spec_from_file_location(f'parts.{name}', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    _loaded[name, version] = module
    return module


def in_use():
    """{part: version} this program uses now, for what it tells the run (the "begins" of each test)."""
    return {name: _using.get(name) or id_of(code_of(name).read_bytes()) for name in SWAPS}


def tell(what):
    if what in said: return
    said.append(what)
    print(f'    {what}', flush=True)


def start_device(name, core, start, shared, to_run, out):
    """Starts a device's process, in the run's core, or in core when it tries that one (its ID; '' otherwise). What it
    is handed is packed here and unpacked there once its core is known: never by the code of another core."""
    import multiprocessing
    process = multiprocessing.Process(target=device_process, args=(name, core, pickle.dumps(start), shared, to_run, str(out)), daemon=True)
    process.start()
    return process


def device_process(name, core, start, shared, to_run, out):
    """What a device's process runs: the device part, in the version named now, or of the core it tries."""
    global _trial
    if core:
        place = Path(out, 'core', core).resolve()
        was = os.environ.get('SCREEN_DRIVER_CORE', '')
        os.environ['SCREEN_DRIVER_CORE'] = core
        for module in [m for m in sys.modules if m.split('.')[0] in ('driver', 'parts')]: del sys.modules[module]
        sys.path[:] = [str(place), *(p for p in sys.path if not was or Path(p or '.').resolve() != Path(out, 'core', was).resolve())]
        _trial = True
        if code_root() != place: raise ImportError(f'the driver was loaded from {code_root()}, not from the core on trial, {place}')
    use(out)
    part('device').work(name, pickle.loads(start), shared, to_run)


# --- one core swap at a time (FRAME-PLAN.md section 7)

def run_id(points): return f"{points[0].get('run', '')} {points[0].get('at', '')}" if points else ''


def swap_now(out, points):
    """The swap in flight in this run, as written down; None when there is none: also when what is there is left from
    a run that is gone, or of a command that was cut off before it told the run."""
    from driver import disk
    found = disk.read_json(Path(out, SWAP))
    if not isinstance(found, dict) or found.get('run') != run_id(points): return None
    heard = any(p.get('event') == 'fixed' and p.get('core') == found.get('core') for p in points)
    return found if heard or 0 <= time.time() - found.get('time', 0) < UNTOLD else None


def begin_swap(out, points, swap, instead_of=None):
    """Writes a swap down as the one in flight. ('', what is to be said) when it is; (the swap that is in flight
    already, '') when there is another than instead_of. swap: core, from, kind (trial, all, back), devices."""
    from driver import disk
    path = Path(out, SWAP)
    with disk.lock(path):    # two commands at the same moment: one after the other
        there = swap_now(out, points)
        if there and there.get('core') != (instead_of or {}).get('core'): return there, ''
        left = path.exists() and not there
        disk.write_json(path, {**swap, 'run': run_id(points), 'time': time.time(), 'at': time.strftime('%H:%M:%S')})
    return '', 'a core swap left behind by a run that is gone, or by a command that was cut off, is taken over' if left else ''


def end_swap(out):
    """The swap has settled: the next one can come."""
    from driver import disk
    path = Path(out, SWAP)
    with disk.lock(path): path.unlink(missing_ok=True)


# --- starting the run in its core

def copy_for(out):
    """The folder of the frame's copy a run uses, made if it isn't there."""
    from driver import disk
    content = Path(__file__).read_bytes()
    place = Path(out, COPY, id_of(content)).resolve()
    if not (place / 'frame.py').exists() or (place / 'frame.py').read_bytes() != content: disk.write(place / 'frame.py', content)
    return place


def launch(a):
    """Starts the run from a snapshot of the driver's code (see core.py), and stays to start it again from another one
    when the run hands over (run.py --core). Gives the run's exit code.

    A new core that can not take the run over (it ends before it says "carried on") gets one more chance in no way:
    the run goes back to the core it had, which says so in points.jsonl ("core failed", then "carried on" with back).
    Only when that fails too does the run stop, as if cut off: --resume goes on with it."""
    from driver import cases, core, disk
    from driver.home import HOME
    mine = copy_for(a.out)
    try: now = core.snapshot(a.out, frame_in=mine)
    except core.CoreError as e: raise SystemExit(f'nothing was run: {e}') from None
    core.tidy(a.out, {now})
    argv, back = sys.argv[1:], None    # back: the core to go back to when the one starting now can't take over
    while True:
        env = {**os.environ, 'SCREEN_DRIVER_HOME': str(HOME), 'SCREEN_DRIVER_CORE': now, 'SCREEN_DRIVER_LAUNCHER': str(os.getpid()),
               'SCREEN_DRIVER_FRAME': str(mine),
               'SCREEN_DRIVER_BUILT': '1'}    # built already, if it had to be: not once more in there
        told_before = len(cases.points(a.out) or [])
        program = subprocess.Popen([sys.executable, str(core.folder(a.out, now) / 'run.py'), *argv], env=env)
        keep_alive = threading.Event() if back else None
        if keep_alive: threading.Thread(target=still_alive, args=(a.out, keep_alive), daemon=True).start()
        stopped_by_hand = False
        while True:
            try: code = program.wait(); break
            except KeyboardInterrupt: stopped_by_hand = True    # it has the Ctrl+C too, and ends as it does without a snapshot
        if keep_alive: keep_alive.set()
        if back and not took_over(a.out, told_before, now):
            why = f'the new core {now} ended (code {code}) before it took the run over'
            if back == now:
                print(f'{why}, and so did the one before it: the run stops here. --resume goes on with it', flush=True)
                disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': '', 'why': why}, locked=False)
                return 2
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            # the run's own program is gone: the launcher is the only writer now
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now    # a second failure ends it
            continue
        told = cases.points(a.out) or []
        if code != core.HANDOVER and back and back != now and not stopped_by_hand and told and told[-1].get('event') not in ('done', 'core'):
            # a new core that took the run over and broke later in it: once more in the one it had before
            why = f'the new core {now} ended (code {code}) in the middle of the run'
            print(f'{why}: the run goes back to core {back}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': now, 'back_to': back, 'why': why}, locked=False)
            now, argv = back, ['--carry-on', '--carry-back', *sys.argv[1:]]
            back = now
            continue
        if code != core.HANDOVER: return code
        nxt = disk.read_json(Path(a.out, 'core', 'next.json'), {})
        then = nxt.get('core', '')
        if not then or not core.is_whole(core.folder(a.out, then), then):
            print(f'the run was to go on in core {then or "?"}, which is not there whole: it goes on in core {now}, which it had', flush=True)
            disk.append_json(Path(a.out, 'points.jsonl'), {'event': 'core failed', 'at': time.strftime('%H:%M:%S'), 'to': then, 'back_to': now,
                                                           'why': 'the new core is not there whole'}, locked=False)
            then = now
        back, now, argv = now, then, ['--carry-on', *sys.argv[1:]]


def took_over(out, told_before, now):
    """Whether the core started last said, in what it wrote after told_before lines, that it carried the run on."""
    from driver import cases
    return any(p.get('event') == 'carried on' and p.get('core') == now for p in (cases.points(out) or [])[told_before:])


def still_alive(out, done):
    """While one core hands over to another, the run still counts as going on: for --fixed, --add, --wait, watch-out."""
    while not done.wait(2):
        try: Path(out, 'alive').touch()
        except OSError: pass
