# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Device quirks (FRAME-PLAN.md section 6): what one kind of device needs besides the core, as small packages in
quirks/, chosen by the device's traits in quirks.yaml. The core asks with d.quirk('hook', ...): the first package of
the device that has that hook does it, and says so by giving back something other than None; otherwise the core
does what it does on every device.

A trait that can't be read is unknown: an entry that asks for it doesn't fit. A trait or a package in quirks.yaml
that this driver doesn't know is said, and that entry is left out; the rest goes on (as with flags in YAML)."""
import importlib.util
import operator
import re
from pathlib import Path

import yaml


PLACE = 'quirks.yaml'
FOLDER = 'quirks'
# Android's version by its API level, for a device that names its version in words (a preview)
BY_LEVEL = {26: 8, 27: 8, 28: 9, 29: 10, 30: 11, 31: 12, 32: 12, 33: 13, 34: 14, 35: 15, 36: 16, 37: 17}
COMPARE = {'<=': operator.le, '>=': operator.ge, '<': operator.lt, '>': operator.gt, '=': operator.eq, '==': operator.eq, '!=': operator.ne}


def root(): return Path(__file__).resolve().parent.parent    # the run's code: in its snapshot, or the driver's folder


def traits(d):
    """{trait: value} of a device, from what it says of itself; None for one it didn't say."""
    def prop(name):
        try: return d.sh(f'getprop {name}').strip()
        except Exception: return ''    # a device that can't say: the trait is unknown, and nothing is chosen by it
    release, level = prop('ro.build.version.release'), prop('ro.build.version.sdk')
    android = int(release.split('.')[0]) if release.split('.')[0].isdigit() else BY_LEVEL.get(int(level) if level.isdigit() else 0)
    serial = str(getattr(d, 'serial', ''))
    emulator = prop('ro.kernel.qemu') == '1' or prop('ro.boot.qemu') == '1' or serial.startswith('emulator-')
    return {'android': android, 'maker': prop('ro.product.manufacturer').lower() or None, 'emulator': emulator}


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


def chosen(has, path=None, folder=None):
    """The names of the packages a device with these traits uses, in order, and what was said on the way."""
    found, said = entries(path)
    folder = Path(folder or root() / FOLDER)
    names = []
    for n, entry in enumerate(found, 1):
        where = f'quirks.yaml, entry {n}'
        if not isinstance(entry, dict) or not isinstance(entry.get('when'), dict) or not isinstance(entry.get('use'), list):
            said.append(f'{where} is not written as "when: {{trait: value}}" and "use: [package]": left out'); continue
        unknown = [t for t in entry['when'] if t not in ('android', 'maker', 'emulator')]
        if unknown: said.append(f'{where} asks for {", ".join(map(str, unknown))}, which this driver can not tell of a device: left out'); continue
        try:
            if not all(fits(t, wanted, has.get(t)) for t, wanted in entry['when'].items()): continue
        except ValueError as e: said.append(f'{where}: {e}: left out'); continue
        for name in entry['use']:
            if not (folder / f'{name}.py').exists(): said.append(f'{where} uses {name}, and there is no quirks/{name}.py: left out')
            elif name not in names: names.append(name)
    return names, said


def check(path=None, folder=None):
    """For a core's check: quirks.yaml says nothing this driver would leave out. Raises SystemExit with what is wrong."""
    wrong = []
    for has in ({'android': a, 'maker': None, 'emulator': e} for a in range(4, 40) for e in (True, False)):
        wrong += [x for x in chosen(has, path, folder)[1] if x not in wrong]
    found, _ = entries(path)
    makers = {e['when']['maker'] for e in found if isinstance(e, dict) and isinstance(e.get('when'), dict) and 'maker' in e['when']}
    for maker in makers: wrong += [x for x in chosen({'android': 10, 'maker': str(maker).lower(), 'emulator': False}, path, folder)[1] if x not in wrong]
    if wrong: raise SystemExit('quirks.yaml is not in order:\n' + '\n'.join(wrong))


class Quirks:
    """The quirk packages one device uses."""

    def __init__(self, names=(), folder=None):
        self.names, self.packages, self.said = list(names), [], []
        folder = Path(folder or root() / FOLDER)
        for name in self.names:
            try:
                spec = importlib.util.spec_from_file_location(f'quirks.{name}', folder / f'{name}.py')
                package = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(package)
                self.packages.append((name, package))
            except Exception as e:    # its own mistake: the device goes on without it, and that is said
                self.said.append(f'the quirk {name} can not be loaded ({type(e).__name__}: {e}): this device goes on without it')

    def ask(self, d, hook, *args):
        """What the first package with this hook gives back; None when none has it (the core then does its own)."""
        for _, package in self.packages:
            if hasattr(package, hook):
                done = getattr(package, hook)(d, *args)
                if done is not None: return done
        return None


def described(has, names):
    """A device's traits and quirks, in a line: "Android 10, motorola, an emulator; quirks: none"."""
    kind = ', '.join(x for x in (f"Android {has['android']}" if has.get('android') else 'Android ?', has.get('maker') or 'maker ?',
                                 'an emulator' if has.get('emulator') else '') if x)
    return f"{kind}; quirks: {', '.join(names) or 'none'}"


def explain(asked, folder):
    """For run.py --explain -d: what each device asked for is, and which quirks it would use. Read from the device."""
    from driver import health
    from parts.choosing import chosen as devices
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
    names, said = chosen(has, path, folder)
    quirks = Quirks(names, folder)
    return has, quirks, said + quirks.said
