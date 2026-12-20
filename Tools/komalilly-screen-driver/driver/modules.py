# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Modules: files with steps of their own that are plugged in by lying in a folder named modules, the driver's or a
project's. Whatever is wrong with one stays with the tests that use it. It is tried in a program of its own first, so
one that never comes to an end, or ends the program it is in, is found out there. One that is changed during a run is
taken anew between two tests. See README.md, "Modules".

Hooks: functions of a module the driver calls by themselves. before(d) and after(d) around every test; joins(d) when a
device is ready, and again after it was started again; leaves(d) when it leaves the run; before_run(run) once, before
any device begins. A Stuck from one stops what it guards (the run, that device, that test); anything else it does wrong
leaves the module out from then on, as it would a step.

ABOUT, optional: {'kit': the kit's VERSION it was written for, 'uses': steps of other modules it calls with do(),
'hooks': the hooks it has}. A version whose uses aren't there yet waits, and the one before stays in use, until they
come; a version for another kit, or whose hooks aren't what it says, is out of order."""
import ast
import contextlib
import hashlib
import re
import subprocess
import sys
import threading
import time
import traceback
import types
from pathlib import Path

from . import disk, steps
from .droid import Halted, Stuck
from .home import HOME

OWN = HOME / 'modules'    # the driver's own folder's, also when this code runs from a snapshot
TRIED = Path(__file__).resolve().parent / '__pycache__' / 'modules-tried.json'    # what came of each, as long as it is the same file
TRY = 20    # seconds one may take to be loaded

loaded = {}    # file: the module, as it is now
broken = {}    # file: why it is out of order
stale = {}    # file: why its newest version isn't used, but the one before
ids = {}    # file: what tells the version that is used from any other: the first of its content's SHA-256
seen = {}    # file: that of the version looked at last, in order or not
own = {}    # file: its steps, {name: function}
used = {}    # {a module's name: its version}, of those that had a step done since a test began
in_use = threading.Lock()    # held while a test runs: its modules stay the same from its first step to its last
waiting = {}    # file: what its newest version waits for, (source, why): steps of another module that aren't there yet
joined = {}    # file: the module whose joins() was done on the device of this process, which has to do its leaves()
device = None    # the device of this process, once it is ready (see join()); None in the run's own program
NEEDS = {}    # what their steps need of a device: {name: what it is}
HOOKS = ('before', 'after', 'joins', 'leaves', 'before_run')
KIT = 1    # the version of driver/kit.py: what a module can use. Raised only when that changes in a way that breaks one
PART = 'a module that is in order'    # what a step needs that can't even say what it needs: no device has it


def tell_of(error):
    """What went wrong and where, in one line."""
    at = [f for f in traceback.extract_tb(error.__traceback__) if 'importlib' not in f.filename and Path(f.filename).name != Path(__file__).name]
    line = getattr(error, 'lineno', None) or (at[-1].lineno if at else None)
    return f'{type(error).__name__}: {" ".join(str(error).split())[:200]}' + (f' (line {line})' if line else '')


def steps_in(file):
    """The names of the steps a file is about, also when it can't be loaded."""
    try: return re.findall(r'''^@step\(\s*['"]([^'"]+)['"]''', file.read_text(encoding='utf8', errors='replace'), re.M)
    except OSError: return []


class ReachesIn(ImportError):
    """A module uses what isn't meant for modules."""
    def __init__(self, why, lineno): super().__init__(why); self.lineno = lineno


def only_the_kit(file, source):
    """Of the driver a module may use driver.kit only, and of other modules only their steps: then each can be changed,
    or be out of order, without the others."""
    others = {f.stem for f in file.parent.glob('*.py') if f != file and not f.name.startswith('_')} if file.parent.name == 'modules' else set()
    for line in ast.walk(ast.parse(source)):
        if isinstance(line, ast.ImportFrom) and line.module: used = [f'{line.module}.{x.name}' for x in line.names]
        elif isinstance(line, ast.Import): used = [x.name for x in line.names]
        else: continue
        for name in used:
            if name.split('.')[0] == 'driver' and name.split('.')[1:2] != ['kit']: raise ReachesIn(f'it uses {name}; a module uses driver.kit only', line.lineno)
            if name.split('.')[0] in others: raise ReachesIn(f'it uses the module {name.split(".")[0]}; its steps can be used with do(d, "name of the step", ...)', line.lineno)


@contextlib.contextmanager
def one_at_a_time():
    """The devices' processes try modules one after the other: the first does it, and the others find what came of it.
    The lock is free the moment its holder ends, also when it is killed. One that is held longer than two trials take
    is gone without: trying a module twice does no harm."""
    held = contextlib.ExitStack()
    try: held.enter_context(disk.lock(TRIED, patience=2 * TRY))
    except OSError: pass    # held too long (disk.Busy), or a folder that can't be written to
    with held: yield


def trial(file, may_replace=False):
    """Loads it in a program of its own; why that didn't work, or ''. may_replace: see take()."""
    try: key = hashlib.sha256(file.read_bytes() + b''.join(p.read_bytes() for p in (Path(steps.__file__), Path(__file__), Path(__file__).with_name('kit.py')))).hexdigest()
    except OSError as e: return tell_of(e)
    with one_at_a_time():
        known = disk.read_json(TRIED, {})
        if not isinstance(known, dict): known = {}
        if known.get(str(file)) == key: return ''
        bad = known.get(f'out of order: {file}') or {}
        # another device found that a moment ago. Not for long: what it misses on this computer may be there by then
        if bad.get('key') == key and 0 <= time.time() - bad['at'] < 60: return bad['why']
        why = tried(file, may_replace)
        known[f'out of order: {file}' if why else str(file)] = {'key': key, 'at': time.time(), 'why': why} if why else key
        with contextlib.suppress(OSError):    # then it is tried again the next time
            disk.write_json(TRIED, known)
        return why


def tried(file, may_replace):
    code = ("import sys; sys.path[:0] = sys.argv[2:]\nfrom pathlib import Path\nfrom driver import modules\n"
            f"file = Path(sys.argv[1]); modules.take(file, file.read_bytes(), {may_replace})\nprint('=' + next(iter(modules.broken.values()), ''))")
    try:
        done = subprocess.run([sys.executable, '-c', code, str(file), str(Path(__file__).resolve().parent.parent), str(file.parent)],
                              capture_output=True, text=True, encoding='utf8', errors='replace', timeout=TRY, stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired: return f'it was not loaded after {TRY} s'
    except OSError as e: return tell_of(e)
    said = [x for x in done.stdout.splitlines() if x.startswith('=')]
    if not said: return f'it ended the program it was tried in (with {done.returncode})'
    return said[-1][1:]


def id_of(source): return hashlib.sha256(source).hexdigest()[:8]


def take(file, source, may_replace=False):
    """Loads it here from its content, source; all its steps count, or none. may_replace: one of its steps may take the
    place of another, as those of a project's app.py may; a module can't change what a step means that tests use already."""
    before, steps.STEPS_OF = dict(steps.STEPS), None if may_replace else file
    broken.pop(file, None)
    try:
        only_the_kit(file, source)
        module = types.ModuleType(f'module_{re.sub(r"[^A-Za-z0-9]", "_", file.stem)}')
        module.__file__ = str(file)
        # not from the file once more: it can be another one by now, and what Python keeps of it goes by the second
        exec(compile(source, str(file), 'exec'), module.__dict__)
        needs = getattr(module, 'NEEDS', {})
        if not isinstance(needs, dict): raise TypeError('NEEDS is written as {"name": "what it is"}')
        for name in HOOKS:
            if not callable(getattr(module, name, len)): raise TypeError(f'{name} is a function' + (' of the run' if name == 'before_run' else ' of the device'))
        about = getattr(module, 'ABOUT', None)
        if about is not None:
            if not isinstance(about, dict): raise TypeError("ABOUT is written as {'kit': 1, 'uses': [...], 'hooks': [...]}")
            if about.get('kit', KIT) != KIT: raise TypeError(f"it was written for the kit's version {about['kit']}, and this driver's is {KIT}: see README.md, \"Modules\"")
            has = sorted(name for name in HOOKS if hasattr(module, name))
            if 'hooks' in about and sorted(about['hooks']) != has:
                raise TypeError(f"ABOUT says its hooks are {sorted(about['hooks']) or 'none'}, and it has {has or 'none'}")
    except (Exception, SystemExit) as e:
        broken[file] = tell_of(e)
        steps.STEPS.clear(); steps.STEPS.update(before)
        return
    finally: steps.STEPS_OF = None
    NEEDS.update(needs)
    loaded[file], ids[file] = module, id_of(source)
    own[file] = {name: f for name, f in steps.STEPS.items() if before.get(name) is not f}


def missing(file, source):
    """The steps of other modules this version says it uses (ABOUT 'uses') that aren't there now; read without running it."""
    try:
        tree = ast.parse(source)
        about = next((ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign)
                      and any(getattr(t, 'id', '') == 'ABOUT' for t in node.targets)), {})
        uses = about.get('uses', []) if isinstance(about, dict) else []
    except (SyntaxError, ValueError, TypeError): return []    # what is wrong with it the trial says
    theirs = {name for f, its in own.items() if f != file for name in its}
    return [name for name in uses if name not in theirs and name not in steps.STEPS]


def renew(file, source):
    """Takes a module that is there, or a new version of one, and says what came of it. What can't be used doesn't push
    out the version before: that one stays as it was. One that waits for steps of another module is looked at again
    each time, and taken when they are there."""
    was = file in loaded
    lacks = missing(file, source)
    if lacks:
        said = waiting.get(file, (None,))[0] != source
        waiting[file] = source, f"it uses {', '.join(lacks)}, which no module has yet"
        seen.pop(file, None)
        if not said: return ''
        return (f'the module {file.stem} was changed, and waits for {", ".join(lacks)}: the version before, {ids[file]}, stays in use until then' if was
                else f'the module {file.stem} waits for {", ".join(lacks)} before it can be used')
    waited = waiting.pop(file, None) is not None
    why = trial(file)
    try:
        if id_of(file.read_bytes()) != id_of(source): return ''    # it is being written just now: the next look has it whole
    except OSError: return ''
    seen[file] = id_of(source)
    if not was:
        before = broken.get(file)
        if why: broken[file] = why
        else:
            take(file, source)
            if file in loaded and device is not None: join_one(file)    # one that came during the run
        if waited and file in loaded: return f'the module {file.stem} has what it waited for: version {ids[file]} from now on'
        return f'the module {file.stem} is in order now: version {ids[file]}' if (before or waited) and file in loaded else ''
    if not why:
        mine, all_of_them = own[file], dict(steps.STEPS)
        # a project's app.py may have put a step of its own in the place of one of these: that one stays
        others = {name: f for name, f in all_of_them.items() if name in mine and f is not mine[name]}
        for name in mine: steps.STEPS.pop(name, None)
        old = loaded[file]
        take(file, source)
        why = broken.pop(file, '')
        if why: steps.STEPS.clear(); steps.STEPS.update(all_of_them)    # the old one is still loaded: take() put nothing in its place
        else:
            steps.STEPS.update(others)
            if file in joined: hook(file, old, 'leaves', device)    # what the old one did to the device is put back first
            if device is not None: join_one(file)
    if why:
        stale[file] = why
        return f'the module {file.stem} was changed, but is out of order: {why}. The version before, {ids[file]}, stays in use'
    stale.pop(file, None)
    return f'the module {file.stem} was changed: version {ids[file]} from now on' + (', with what it waited for' if waited else '')


def load(*folders):
    """Plugs in what lies in these folders, and what was changed there since; a file that begins with _ is left alone.
    Nothing while a test runs. What became of modules that were there already, a line for each."""
    if not in_use.acquire(blocking=False): return []
    try:
        told, there = [], [f for folder in folders for f in sorted(Path(folder).glob('*.py')) if not f.name.startswith('_')]
        for file in [f for f in (*loaded, *broken) if f.parent in map(Path, folders) and f not in there and not f.exists()]:
            for name, f in own.pop(file, {}).items():
                if steps.STEPS.get(name) is f: del steps.STEPS[name]
            if file in joined: hook(file, joined[file], 'leaves', device)    # what it did to the device is put back
            if loaded.pop(file, None): told.append(f'the module {file.stem} is not there any more')
            for of in (broken, stale, ids, seen, waiting): of.pop(file, None)
        for file in there:
            try: source = file.read_bytes()
            except OSError as e:
                if file not in loaded: broken[file] = tell_of(e)
                continue
            if seen.get(file) == id_of(source): continue
            for _ in range(3):    # it may be being written just now
                said = renew(file, source)
                if said: told.append(said)
                if file in seen or file in waiting: break
                time.sleep(.3)
                with contextlib.suppress(OSError): source = file.read_bytes()
        for file in [f for f in there if f in waiting]:    # what they wait for may have come after them just now
            said = renew(file, waiting[file][0])
            if said: told.append(said)
        return told
    finally: in_use.release()


def find(name):
    """The step of this name, written down as used by the test that is running; None when there is none."""
    found = steps.STEPS.get(name)
    for file, its in own.items():
        if found and its.get(name) is found: used[file.stem] = ids[file]
    return found


def wanted(names):
    """{module: version} of those that have these steps, or would have them if they were in order: what a test goes by that
    can't even begin."""
    return {file.stem: ids.get(file, seen.get(file, '')) for file in (*loaded, *broken) if names & set(steps_in(file))}


def newer(those):
    """Whether one of these {module: version} is another one by now."""
    now = {file.stem: ids.get(file, seen.get(file, '')) for file in (*loaded, *broken)}
    return any(name in now and now[name] != version for name, version in those.items())


def why_not(name):
    """Why there is no step of this name, when a module that is out of order, or waits, has one; None otherwise."""
    return next((f'it is in the module {file.stem}, which is out of order: {why}' for file, why in broken.items() if name in steps_in(file)),
                next((f'it is in the module {file.stem}, which waits: {why}' for file, (_, why) in waiting.items() if name in steps_in(file)), None))


def hook(file, module, what, *args):
    """Has a module do one of its hooks; what it gives back that is worth knowing, as a line, or ''. A Stuck goes on to
    whoever asked: it stops what the hook guards. Anything else leaves the module's hooks out from then on (its steps
    stay), and is said."""
    do = getattr(module, what, None)
    if not do: return ''
    try:
        said = do(*args)
        return f'the module {file.stem}: {said}' if isinstance(said, str) and said.strip() else ''
    except Stuck as e:
        if what == 'leaves': return f'the module {file.stem} could not put back what it did: {e}'    # it is leaving anyway
        raise
    except Halted:
        raise    # the run told the device to stop (a core swap, --fast): not the module going wrong
    except Exception as e:
        print(f'    the module {file.stem} does none of its hooks from now on: its "{what}" went wrong: {tell_of(e)}')
        for name in HOOKS:
            with contextlib.suppress(AttributeError): delattr(module, name)
        return f'the module {file.stem} does none of its hooks from now on: its "{what}" went wrong: {tell_of(e)}'
    finally:
        if what == 'leaves': joined.pop(file, None)


def around(what, d):
    """Has each module do what it does "before" or "after" every test. A Stuck makes the test stuck."""
    for file, module in list(loaded.items()): hook(file, module, what, d)


def join_one(file):
    module = loaded[file]
    if hasattr(module, 'joins') or hasattr(module, 'leaves'): joined[file] = module    # leaves() even when joins() broke halfway
    said = hook(file, module, 'joins', device)
    if said: print(f'    {said}')
    return said


def join(d):
    """The device of this process is ready, the first time or once more after it was started again: each module does
    its joins(). A Stuck: the device can't be in the run (it goes on to the caller)."""
    global device
    device = d
    return [said for file in list(loaded) if (said := join_one(file))]


def leave():
    """The device of this process leaves the run: each module that joined puts back what it did. What went wrong, a line each."""
    return [said for file, module in list(joined.items()) if (said := hook(file, module, 'leaves', device))]


def before_run(run):
    """Once in the run's own program, before any device begins. A Stuck: the run can't go on (it goes on to the caller)."""
    for file, module in list(loaded.items()): hook(file, module, 'before_run', run)


def told():
    """One line for each, for people."""
    return ([f'  {file.stem}: ' + ', '.join(steps_in(file) or ['no steps']) + (f' (its newest version is OUT OF ORDER, the one before is used: {stale[file]})' if file in stale else '')
             + (f' (its newest version WAITS, the one before is used: {waiting[file][1]})' if file in waiting else '') for file in loaded]
            + [f'  {file.stem}: OUT OF ORDER: {why}' for file, why in broken.items()]
            + [f'  {file.stem}: WAITS: {why}' for file, (_, why) in waiting.items() if file not in loaded])
