# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Modules: files with steps of their own that are plugged in by lying in a folder named modules, the driver's or a
project's. Whatever is wrong with one stays with the tests that use it. It is tried in a program of its own first, so
one that never comes to an end, or ends the program it is in, is found out there. See README.md, "Modules"."""
import ast
import contextlib
import hashlib
import importlib.util
import json
import re
import subprocess
import sys
import traceback
from pathlib import Path

from . import steps

OWN = Path(__file__).resolve().parent.parent / 'modules'
TRIED = Path(__file__).resolve().parent / '__pycache__' / 'modules-tried.json'    # what came of each, as long as it is the same file
TRY = 20    # seconds one may take to be loaded

loaded = {}    # file: the module, as it is now
broken = {}    # file: why it is out of order
NEEDS = {}    # what their steps need of a device: {name: what it is}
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


def only_the_kit(file):
    """Of the driver a module may use driver.kit only, and of other modules only their steps: then each can be changed,
    or be out of order, without the others."""
    others = {f.stem for f in file.parent.glob('*.py') if f != file and not f.name.startswith('_')} if file.parent.name == 'modules' else set()
    for line in ast.walk(ast.parse(file.read_text(encoding='utf8'))):
        if isinstance(line, ast.ImportFrom) and line.module: used = [f'{line.module}.{x.name}' for x in line.names]
        elif isinstance(line, ast.Import): used = [x.name for x in line.names]
        else: continue
        for name in used:
            if name.split('.')[0] == 'driver' and name.split('.')[1:2] != ['kit']: raise ReachesIn(f'it uses {name}; a module uses driver.kit only', line.lineno)
            if name.split('.')[0] in others: raise ReachesIn(f'it uses the module {name.split(".")[0]}; its steps can be used with do(d, "name of the step", ...)', line.lineno)


def trial(file, may_replace=False):
    """Loads it in a program of its own; why that didn't work, or ''. may_replace: see take()."""
    try: key = hashlib.sha256(file.read_bytes() + b''.join(p.read_bytes() for p in (Path(steps.__file__), Path(__file__), Path(__file__).with_name('kit.py')))).hexdigest()
    except OSError as e: return tell_of(e)
    try: known = json.loads(TRIED.read_text(encoding='utf8'))
    except (OSError, ValueError): known = {}
    if known.get(str(file)) == key: return ''
    code = ("import sys; sys.path[:0] = sys.argv[2:]\nfrom pathlib import Path\nfrom driver import modules\n"
            f"modules.take(Path(sys.argv[1]), {may_replace})\nprint('=' + next(iter(modules.broken.values()), ''))")
    try:
        done = subprocess.run([sys.executable, '-c', code, str(file), str(Path(__file__).resolve().parent.parent), str(file.parent)],
                              capture_output=True, text=True, encoding='utf8', errors='replace', timeout=TRY, stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired: return f'it was not loaded after {TRY} s'
    except OSError as e: return tell_of(e)
    said = [x for x in done.stdout.splitlines() if x.startswith('=')]
    if not said: return f'it ended the program it was tried in (with {done.returncode})'
    if said[-1] != '=': return said[-1][1:]
    with contextlib.suppress(OSError):    # then it is tried again the next time
        TRIED.parent.mkdir(exist_ok=True)
        TRIED.write_text(json.dumps({**known, str(file): key}), encoding='utf8')
    return ''


def take(file, may_replace=False):
    """Loads it here; all its steps count, or none. may_replace: one of its steps may take the place of another, as those
    of a project's app.py may; a module can't change what a step means that tests use already."""
    before, steps.STEPS_OF = dict(steps.STEPS), None if may_replace else file
    broken.pop(file, None)
    try:
        only_the_kit(file)
        spec = importlib.util.spec_from_file_location(f'module_{re.sub(r"[^A-Za-z0-9]", "_", file.stem)}', file)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        needs = getattr(module, 'NEEDS', {})
        if not isinstance(needs, dict): raise TypeError('NEEDS is written as {"name": "what it is"}')
        for name in ('before', 'after'):
            if not callable(getattr(module, name, len)): raise TypeError(f'{name} is a function of the device')
    except (Exception, SystemExit) as e:
        broken[file] = tell_of(e)
        steps.STEPS.clear(); steps.STEPS.update(before)
        return
    finally: steps.STEPS_OF = None
    NEEDS.update(needs)
    loaded[file] = module


def load(*folders):
    """Plugs in what lies in these folders and isn't yet; a file that begins with _ is left alone."""
    for file in (f for folder in folders for f in sorted(Path(folder).glob('*.py')) if not f.name.startswith('_')):
        if file in loaded or file in broken: continue
        why = trial(file)
        if why: broken[file] = why
        else: take(file)


def why_not(name):
    """Why there is no step of this name, when a module that is out of order has one; None otherwise."""
    return next((f'it is in the module {file.stem}, which is out of order: {why}' for file, why in broken.items() if name in steps_in(file)), None)


def around(what, d):
    """Has each module do what it does "before" or "after" every test. One that can't is left out from then on."""
    for file, module in list(loaded.items()):
        do = getattr(module, what, None)
        if not do: continue
        try: do(d)
        except Exception as e:
            print(f'    the module {file.stem} is left out from now on, its "{what}" went wrong: {tell_of(e)}')
            delattr(module, what)


def told():
    """One line for each, for people."""
    return [f'  {file.stem}: ' + ', '.join(steps_in(file) or ['no steps']) for file in loaded] + [f'  {file.stem}: OUT OF ORDER: {why}' for file, why in broken.items()]
