# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The frame (FRAME-PLAN.md, section 1): it loads the driver's parts in the version a run is to use, and keeps every
version it was given, so that going back is one line. It is small and plain on purpose: it can only change when the
run starts again (it is in the core snapshot), while a part can change during a run.

What a run uses is written in its folder, in versions.yaml ("the manifest" of the plan; manifest.json is something
else: what ran where, as it happened):

    parts:
      tests: 3f2a9c1b0d4e     # the version of parts/tests.py to use, kept as parts/tests/3f2a9c1b0d4e.py in out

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

A version of a part that speaks another version of a format than the run's code is refused before it is loaded: it
would misread what the others hand it. SPEAKS is read from the file, not run, so a part that can't even load is
still said plainly. A part that says nothing speaks each format as it was on 21 December 2026: version 1."""
import ast
import hashlib
import importlib
import importlib.util
from pathlib import Path

import yaml

from driver import disk

VERSIONS = 'versions.yaml'    # in out: which version of each part a run uses
STORE = 'parts'    # in out: every version a run was given, PART/ID.py
SWAPS = ('tests', 'device')    # the parts that can change during a run (see above)

FIRST = 1    # the version of a format that a part saying nothing speaks: as it was before parts said so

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


def code_of(part, root=None):
    """The part's file as the run's code has it: in the snapshot it runs from, or in the driver's folder."""
    return Path(root or Path(__file__).resolve().parent) / 'parts' / f'{part}.py'


def keep(out, part, root=None):
    """Keeps the part as it is now (in root, or in the run's code) among the versions of the run in out; its ID. The
    file is there whole or not at all, and the same code is kept once."""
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


def write(out, versions):
    disk.write(Path(out, VERSIONS), '# which version of each part this run uses: see frame.py. A version is kept in parts/PART/ID.py\n'
               + yaml.safe_dump({'parts': dict(versions)}, sort_keys=True))


def named():
    """{part: version} as versions.yaml says now; read again only when it was changed. Nothing when there is no run, no
    file, or a file that can't be read just now (then what was read last counts, and it is said once)."""
    global _seen
    if _out is None: return {}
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
    for node in ast.parse(path if isinstance(path, bytes) else Path(path).read_bytes()).body:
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
    for path in sorted((Path(root or Path(__file__).resolve().parent) / 'parts').glob('*.py')):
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


def device_process(name, start, shared, to_run, out):
    """What a device's process runs: the device part in the version named now."""
    use(out)
    part('device').work(name, start, shared, to_run)

