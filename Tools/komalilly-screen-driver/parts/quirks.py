# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Device quirks (FRAME-PLAN.md section 6): what one kind of device needs besides the core, as small packages in
quirks/, chosen by the device's traits in quirks.yaml. The core asks with d.quirk('hook', ...): the first package of
the device that has that hook does it, and says so by giving back something other than None; otherwise the core
does what it does on every device.

A trait that can't be read is unknown: an entry that asks for it doesn't fit. A trait or a package in quirks.yaml
that this driver doesn't know is said, and that entry is left out; the rest goes on (as with flags in YAML).

The quirks are not part of the core (owner, 21 Dec: "what if a core is switched in that doesn't have the quirks in
it?"): quirks.yaml and quirks/ are read from the driver's own folder, like modules, whichever core runs. Each device
takes them as its process starts, and again before a test when they were changed since (renew()). A core has to ask for every hook of the packages in use: one that doesn't
is refused at its check, so a swap can't leave a quirk behind unasked (check(), asked())."""
import ast
import hashlib
import operator
import re
import subprocess
import sys
import types
from pathlib import Path

import yaml

from driver.home import HOME, running_place

PLACE = 'quirks.yaml'
FOLDER = 'quirks'
# Android's version by its API level, for a device that names its version in words (a preview)
BY_LEVEL = {26: 8, 27: 8, 28: 9, 29: 10, 30: 11, 31: 12, 32: 12, 33: 13, 34: 14, 35: 15, 36: 16, 37: 17}
TRAITS = ('android', 'maker', 'emulator', 'width', 'height', 'dp')    # none has to be there: one a device doesn't say fits nothing
NUMBERS = ('android', 'width', 'height', 'dp')
COMPARE = {'<=': operator.le, '>=': operator.ge, '<': operator.lt, '>': operator.gt, '=': operator.eq, '==': operator.eq, '!=': operator.ne}


def root(): return HOME    # the driver's own folder: the same quirks whichever core runs


def code_root(): return Path(__file__).resolve().parent.parent    # the core that runs: its snapshot, or the driver's folder


ASKS = re.compile(r"""\.(?:quirk|quirks_every)\(\s*['"](\w+)['"]""")


def asked(core=None):
    """The hooks that are asked for: by the core's code (in core, or the one running), and by the modules."""
    core = Path(core or code_root())
    places = [*(p for folder in ('driver', 'parts') for p in (core / folder).glob('*.py')), *(HOME / 'actions').glob('*.py'), *running_place().glob('*.py'),
              *(HOME / 'modules').glob('*.py'), *HOME.glob('projects/*/modules/*.py'), *HOME.glob('projects/*/*.py')]
    found = set()
    for path in places:
        try: found |= set(ASKS.findall(path.read_text(encoding='utf8', errors='replace')))
        except OSError: pass
    return found


def hooks_of(path):
    """The hooks a package has: its functions whose names don't begin with _."""
    return {n.name for n in ast.parse(Path(path).read_bytes()).body if isinstance(n, ast.FunctionDef) and not n.name.startswith('_')}


def unasked(names, folder=None, core=None):
    """What of these packages no code asks for, in words: a quirk that would quietly do nothing."""
    folder, there = Path(folder or root() / FOLDER), asked(core)
    wrong = []
    for name in names:
        try: missing = sorted(hooks_of(folder / f'{name}.py') - there)
        except (OSError, SyntaxError, ValueError): continue    # said where it is loaded
        if missing: wrong.append(f'the quirk {name} has {", ".join(missing)}, which this core never asks for: it would do nothing')
    return wrong


def traits(d):
    """{trait: value} of a device, from what it says of itself; None for one it didn't say."""
    def prop(name):
        try: return d.sh(f'getprop {name}').strip()
        except Exception: return ''    # a device that can't say: the trait is unknown, and nothing is chosen by it
    release, level = prop('ro.build.version.release'), prop('ro.build.version.sdk')
    android = int(release.split('.')[0]) if release.split('.')[0].isdigit() else BY_LEVEL.get(int(level) if level.isdigit() else 0)
    serial = str(getattr(d, 'serial', ''))
    emulator = prop('ro.kernel.qemu') == '1' or prop('ro.boot.qemu') == '1' or serial.startswith('emulator-')
    return {'android': android, 'maker': prop('ro.product.manufacturer').lower() or None, 'emulator': emulator, **screen(d)}


def screen(d):
    """Its screen: width and height in pixels, as it was made to be held, and dp, its shorter side as apps count it
    (what their layouts go by). As it is set now, where somebody changed it."""
    try: said = d.sh('wm size; wm density')
    except Exception: said = ''
    size, density = re.findall(r'size: (\d+)x(\d+)', said), re.findall(r'density: (\d+)', said)    # the last is the one in use
    width, height = map(int, size[-1]) if size else (None, None)
    return {'width': width, 'height': height, 'dp': min(width, height) * 160 // int(density[-1]) if size and density and int(density[-1]) else None}


def fits(trait, wanted, has):
    """Whether a device's value of a trait fits what an entry wants: "motorola", true, 10, "<= 9"."""
    if has is None: return False
    if isinstance(wanted, bool) or isinstance(has, bool): return has is wanted or has == wanted
    found = re.fullmatch(r'\s*(<=|>=|==|!=|<|>|=)?\s*(.+?)\s*', str(wanted))
    how, value = COMPARE[found[1] or '='], found[2]
    if isinstance(has, int):
        if not value.isdigit(): raise ValueError(f'{trait} is a number: "{wanted}" is not one')
        return how(has, int(value))
    return how(str(has).lower(), value.lower())


def entries(path=None):
    """The entries of quirks.yaml, and what is wrong with it as a whole (said; then no quirk is used)."""
    path = Path(path or root() / PLACE)
    if not path.exists(): return [], []
    try: found = (yaml.safe_load(path.read_text(encoding='utf8')) or {}).get('quirks') or []
    except (OSError, yaml.YAMLError, AttributeError) as e: return [], [f'{path.name} can not be read ({type(e).__name__}): no quirk is used']
    if not isinstance(found, list): return [], [f'{path.name}: "quirks" is a list of entries, each with when and use: no quirk is used']
    return found, []


def counts(entry):
    """Whether its project is here. "project: name": only that project's modules ask for these packages; where the
    driver is used without it they would do nothing, and its core would be refused for them."""
    return not entry.get('project') or (HOME / 'projects' / str(entry['project'])).is_dir()


def chosen(has, path=None, folder=None):
    """The names of the packages a device with these traits uses, in order, and what was said on the way."""
    found, said = entries(path)
    folder = Path(folder or root() / FOLDER)
    names = []
    for n, entry in enumerate(found, 1):
        where = f'quirks.yaml, entry {n}'
        if not isinstance(entry, dict) or not isinstance(entry.get('when'), dict) or not isinstance(entry.get('use'), list):
            said.append(f'{where} is not written as "when: {{trait: value}}" and "use: [package]": left out'); continue
        if not counts(entry): continue
        unknown = [t for t in entry['when'] if t not in TRAITS]
        if unknown: said.append(f'{where} asks for {", ".join(map(str, unknown))}, which this driver can not tell of a device: left out'); continue
        try:
            if not all(fits(t, wanted, has.get(t)) for t, wanted in entry['when'].items()): continue
        except ValueError as e: said.append(f'{where}: {e}: left out'); continue
        for name in entry['use']:
            if not (folder / f'{name}.py').exists(): said.append(f'{where} uses {name}, and there is no quirks/{name}.py: left out')
            elif name not in names: names.append(name)
    return names, said


def check(path=None, folder=None, core=None):
    """For a core's check: quirks.yaml says nothing this driver would leave out. Raises SystemExit with what is wrong."""
    wrong = []
    for has in ({'android': a, 'maker': None, 'emulator': e} for a in range(4, 40) for e in (True, False)):
        wrong += [x for x in chosen(has, path, folder)[1] if x not in wrong]
    found, _ = entries(path)
    makers = {e['when']['maker'] for e in found if isinstance(e, dict) and isinstance(e.get('when'), dict) and 'maker' in e['when']}
    for maker in makers: wrong += [x for x in chosen({'android': 10, 'maker': str(maker).lower(), 'emulator': False}, path, folder)[1] if x not in wrong]
    for n, e in enumerate(found, 1):    # also of what no device tried above has
        for t, wanted in (e['when'].items() if isinstance(e, dict) and isinstance(e.get('when'), dict) else ()):
            if t not in NUMBERS: continue
            try: fits(t, wanted, 1)
            except ValueError as why:
                if (said := f'quirks.yaml, entry {n}: {why}: left out') not in wrong: wrong.append(said)
    named = {n for e in found if isinstance(e, dict) and isinstance(e.get('use'), list) and counts(e) for n in e['use']}
    wrong += unasked(sorted(named), folder, core)
    if wrong: raise SystemExit('quirks.yaml is not in order:\n' + '\n'.join(wrong))


TRY = 20    # seconds a changed package may take to be loaded


def id_of(source): return hashlib.sha256(source).hexdigest()[:12]


def package_from(name, source, path):
    """A package from its content: not from what Python kept of its file, which goes by the second and the size."""
    package = types.ModuleType(f'quirks.{name}')
    package.__file__ = str(path)
    exec(compile(source, str(path), 'exec'), package.__dict__)
    return package


def trial(path):
    """Loads a changed package in a program of its own first: one that never comes to an end, or ends the program it is
    in, would take the device's process with it. Why it can't be loaded, or ''."""
    code = "import runpy, sys; sys.path[:0] = sys.argv[2:]; runpy.run_path(sys.argv[1]); print('=loaded')"
    try: done = subprocess.run([sys.executable, '-c', code, str(path), str(code_root())], capture_output=True, text=True,
                               encoding='utf8', errors='replace', timeout=TRY, stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired: return f'it was not loaded after {TRY} s'
    except OSError as e: return f'{type(e).__name__}: {e}'
    if '=loaded' in done.stdout.splitlines(): return ''
    return next((x for x in reversed(done.stderr.splitlines()) if x.strip()), f'it ended the program it was tried in (with {done.returncode})')


def as_it_is(path, folder):
    """What tells quirks.yaml and quirks/ as they are now from any other: {file: its version}."""
    found = {}
    for file in (path, *sorted(folder.glob('*.py'))):
        try: found[file.name] = id_of(file.read_bytes())
        except OSError: found[file.name] = None    # not there, or being written just now
    return found


def renew(d, path=None, folder=None):
    """Between two tests: takes quirks.yaml and quirks/ as they are now when they were changed since this device looked
    last; what came of it, a line each. What can't be used never takes away what is in use: with a quirks.yaml that is
    not in order the choice stays, and of a package that can't be loaded, or has a hook this core never asks for, the
    version before stays. That is said once, until the files are changed again."""
    before = getattr(d, 'quirks', None)
    if not isinstance(before, Quirks): return []
    path, folder = Path(path or root() / PLACE), Path(folder or root() / FOLDER)
    now = as_it_is(path, folder)
    if now == before.seen: return []
    if before.seen is None: before.seen = now; return []    # made without a look at the files (a project's own)
    names, wrong = chosen(d.traits, path, folder) if path.exists() else ([], [f'there is no {path.name} any more'])
    told = []
    if wrong:
        names = before.names
        told.append(f'quirks.yaml or quirks/ was changed, but is not in order: {"; ".join(wrong)}. This device keeps the quirks it has')
    after = Quirks()
    after.names, after.seen = [], now
    old = dict(before.packages)
    for name in names:
        file = folder / f'{name}.py'
        why, package = '', None
        try:
            source = file.read_bytes()
            version = id_of(source)
            if version == before.versions.get(name) and name in old: package = old[name]
            else:
                why = trial(file) or '; '.join(unasked([name], folder))
                if not why: package = package_from(name, source, file)
        except (Exception, SystemExit) as e: why = f'{type(e).__name__}: {e}'
        if package is None:
            if name in old:
                package, version = old[name], before.versions[name]
                if not wrong or file.exists(): told.append(f'the quirk {name} was changed, but can not be used: {why}. The version before, {version}, stays in use')
            else:
                told.append(f'the quirk {name} can not be used: {why}. This device goes on without it')
                continue
        elif name not in old: told.append(f'the quirk {name} is used from now on: version {version}')
        elif package is not old[name]: told.append(f'the quirk {name} was changed: version {version} from now on')
        after.names.append(name)
        after.packages.append((name, package))
        after.versions[name] = version
    told += [f'the quirk {name} is not used any more' for name in old if name not in after.names]
    if as_it_is(path, folder) != now: after.seen = {}    # changed while it was read: looked at again before the next test
    d.quirks = after
    return told


class Quirks:
    """The quirk packages one device uses."""
    seen = None    # quirks.yaml and quirks/ as they were when these were taken (as_it_is())

    def __init__(self, names=(), folder=None):
        self.names, self.packages, self.said, self.versions = list(names), [], [], {}
        folder = Path(folder or root() / FOLDER)
        for name in self.names:
            try:
                source = (folder / f'{name}.py').read_bytes()
                self.packages.append((name, package_from(name, source, folder / f'{name}.py')))
                self.versions[name] = id_of(source)
            except (Exception, SystemExit) as e:    # its own mistake: the device goes on without it, and that is said
                self.said.append(f'the quirk {name} can not be loaded ({type(e).__name__}: {e}): this device goes on without it')

    def ask(self, d, hook, *args):
        """What the first package with this hook gives back; None when none has it (the core then does its own)."""
        for _, package in self.packages:
            if hasattr(package, hook):
                done = getattr(package, hook)(d, *args)
                if done is not None: return done
        return None

    def every(self, d, hook, *args):
        """What each package with this hook gives back, in order, leaving out None."""
        found = []
        for _, package in self.packages:
            if hasattr(package, hook):
                done = getattr(package, hook)(d, *args)
                if done is not None: found.append(done)
        return found


def described(has, names):
    """A device's traits and quirks, in a line: "Android 10, motorola, an emulator, 720 x 1604 (443 dp); quirks: none"."""
    kind = ', '.join(x for x in (f"Android {has['android']}" if has.get('android') else 'Android ?', has.get('maker') or 'maker ?',
                                 'an emulator' if has.get('emulator') else '',
                                 f"{has['width']} x {has['height']}" + (f" ({has['dp']} dp)" if has.get('dp') else '') if has.get('width') else '') if x)
    return f"{kind}; quirks: {', '.join(names) or 'none'}"


def explain(asked, folder):
    """For run.py --explain -d: what each device asked for is, and which quirks it would use. Read from the device."""
    from driver import health
    from running.choosing import chosen as devices
    for name, serial in devices(asked, folder).items():
        said = health.ask(serial, 'shell', 'true', secs=10)
        if said is None: print(f'{name}: does not answer'); continue
        class One: pass
        one = One()
        one.serial, one.sh = serial, lambda command, s=serial: health.ask(s, 'shell', command, secs=10) or ''
        has, quirks, wrong = for_device(one)
        print(f'{name}: {described(has, quirks.names)}')
        for x in wrong: print(f'    {x}')


def for_device(d, path=None, folder=None):
    """The traits of a device, its Quirks, and what was said in choosing them."""
    has = traits(d)
    seen = as_it_is(Path(path or root() / PLACE), Path(folder or root() / FOLDER))    # first: what changes after it is news
    names, said = chosen(has, path, folder)
    quirks = Quirks(names, folder)
    quirks.seen = seen
    return has, quirks, said + quirks.said + unasked(quirks.names, folder)
