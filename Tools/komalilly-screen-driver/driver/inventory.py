# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""devices.yaml: this computer's devices, what each of them has, and so which tests may run there. A test says what it
needs ("test server"), or has a step that needs it; a device it isn't written down for never gets that test."""
import os
import re
from pathlib import Path

from . import disk
from .home import HOME
from .cases import SECRET
from .health import ask, connected, phone_of
from .valid import load, needs, read

FILE = Path(os.environ.get('SCREEN_DRIVER_FILE') or HOME / 'devices.yaml')
TOP = {'build': str, 'install': str, 'values': dict, 'groups': dict, 'devices': dict}
DEVICE = ('serial', 'groups', 'has', 'never', 'note', 'start', 'may be started')
OWN = ('serial', 'groups', 'start', 'may be started')    # a device's own, not a group's

START = '''# This computer's devices, for the screen driver. It stays here: serial numbers don't belong in a repository.
# "python run.py --setup" adds what is connected and says what is missing. README.md has it all, under "Your devices".

# The command that builds the app, and the one that puts it on a device ({serial}); for --build and --install.
# build: ./gradlew assembleDebug
# install: adb -s {serial} install -r app.apk

# Settings the tests ask for. Not passwords: those stay in the environment.
values: {}

# What several devices have in common: a group has the same things in it as a device, without the serial.
groups: {}

# has: what tests may use there (has: [test server]). Nothing is, until it is written down. Ask whose device it is, and
# whether the app on it may be changed. never: tests and steps that must not run there, whatever it has.
devices:
'''


def several(x): return x if isinstance(x, list) else [x] if x else []



def same(listed, serial):
    """Whether a serial in devices.yaml is this one. A phone on Wi-Fi is named by its service, and adb adds " (2)" to
    the name when it found it twice (after the phone came back, say), or by its address, with a port that is another
    one each time: that is still the same phone (see health.phone_of)."""
    return listed == serial or phone_of(listed) == phone_of(serial)

class Devices:
    """The file as it is now, with the project's own on top: read again each time it counts, so that what is added during a
    run counts as well."""

    def __init__(self, folder=None):
        """folder: the project's. What its devices.yaml says about a device, a group or a command replaces what this
        computer's file says; what it doesn't mention stays."""
        self.file = FILE
        self.said, wrong = self.read(FILE)
        own = Path(folder, 'devices.yaml') if folder else None
        if not wrong and own and own.exists() and own.resolve() != FILE.resolve():
            said, wrong = self.read(own, self.said)
            for key, it in said.items():
                if not isinstance(it, dict): self.said[key] = it or self.said.get(key); continue
                under = self.said[key] = dict(self.said.get(key) or {})
                for name, what in it.items():
                    under[name] = {**(under.get(name) or {}), **(what or {})} if key in ('groups', 'devices') else what
            wrong = wrong or list(self.clashes(own))
        if wrong: raise SystemExit('\n'.join(wrong))

    def read(self, file, under=None):
        """(what is in it, what is wrong with it). under: what it goes on top of."""
        try: said = (read(file) if file.exists() else None) or {}
        except Exception as e: return {}, [f"{file}: {' '.join(str(e).split())}"]
        wrong = list(self.mistakes(file, said, under or {}))
        return said, wrong or ([] if under is not None else list(self.clashes(file, said)))

    def part(self, key): return self.said.get(key) or {}

    def mistakes(self, file, said, under):
        if not isinstance(said, dict): yield f'{file}: it has {", ".join(TOP)}'; return
        for key, it in said.items():
            if key not in TOP: yield f'{file}: "{key}" means nothing here; there are {", ".join(TOP)}'
            elif it is not None and not isinstance(it, TOP[key]): yield f'{file}: {key} should be {"text" if TOP[key] is str else "a group of names"}'
        if any(not isinstance(said.get(k) or {}, dict) for k in ('values', 'groups', 'devices')): return
        for name in said.get('values') or {}:
            if SECRET.search(str(name)): yield f'{file}: values: {name} belongs in the environment, not in a file'
        groups = {*(said.get('groups') or {}), *(under.get('groups') or {})}
        for kind in ('groups', 'devices'):
            for name, it in (said.get(kind) or {}).items():
                where = f'{file}: {name}'
                if it is not None and not isinstance(it, dict): yield f'{where}: it has {", ".join(DEVICE)}'; continue
                it = it or {}
                for key in it:
                    if key not in DEVICE or key in OWN and kind == 'groups': yield f'{where}: "{key}" means nothing here'
                if 'may be started' in it and not isinstance(it['may be started'], bool): yield f'{where}: "may be started" is yes or no'
                if it.get('may be started') is True and not it.get('start'): yield f'{where}: "may be started" needs "start", the command that starts it'
                for group in several(it.get('groups')):
                    if group not in groups: yield f'{where}: there is no group "{group}"'
                if kind == 'groups': continue
                if name == 'all' or name in groups: yield f'{where}: that name means several devices already'
                if not it.get('serial') and name not in (under.get('devices') or {}): yield f'{where}: it needs its serial, as "adb devices" shows it'

    def clashes(self, file, said=None):
        """One serial with two names: which of them counts would be chance."""
        serials = {}
        for name, it in ((self.said if said is None else said).get('devices') or {}).items():
            for serial in map(str, several((it or {}).get('serial'))):
                if serial in serials: yield f'{file}: {name}: {serial} is {serials[serial]} already'
                serials[serial] = name

    def name(self, serial):
        """What it is called here; its serial when it isn't in the file."""
        return next((name for name, it in self.part('devices').items() if any(same(s, serial) for s in map(str, several(it.get('serial'))))), serial)

    def known(self, serial):
        """Whether it is in the file. Not "its name is its serial": a device may be named so (21 Dec: --setup then wrote
        it down a second time, under another name, and the file was out of order for every command after it)."""
        return any(same(s, serial) for it in self.part('devices').values() for s in map(str, several(it.get('serial'))))

    def starter(self, name):
        """The command that starts it, when devices.yaml has one AND says "may be started: yes"; else None. Without
        the switch a device is only named as missing: nothing is ever started by mistake."""
        it = self.part('devices').get(name) or {}
        command = it.get('start')
        return str(command) if command and it.get('may be started') is True else None

    def is_here(self, name, here):
        """Whether one of the serials it goes by is among these."""
        return any(same(s, h) for s in self.serials(name) for h in here)

    def serials(self, name): return [str(s) for s in several((self.part('devices').get(name) or {}).get('serial'))]

    def inside(self, group): return [name for name, it in self.part('devices').items() if group in several(it.get('groups'))]

    def all_of(self, serial, key):
        """What it and its groups have under "has" or "never": it all adds up, so no group's ban is ever lost."""
        it = self.part('devices').get(self.name(serial)) or {}
        return {str(x) for x in (*several(it.get(key)), *(x for g in several(it.get('groups')) for x in several((self.part('groups')[g] or {}).get(key))))}

    def in_group(self, serial, group):
        """Whether devices.yaml puts this device in the group."""
        it = self.part('devices').get(self.name(serial)) or {}
        return group in several(it.get('groups'))

    def why_not(self, serial, path, project):
        """Why this device may not do this test, or ''. By its serial: whatever name it is given for a run."""
        found, lacks = needs(path, project), []
        lacks = sorted(found.needs - self.all_of(serial, 'has'))
        banned = sorted((found.names | found.steps) & (self.all_of(serial, 'never') | also_never(self.name(serial))))
        return ' and '.join([f'it needs "{x}"' for x in lacks] + [f'"{x}" must never run there' for x in banned])

    def to_environment(self):
        """The commands and settings, for whoever asks for them; what the environment has itself counts more."""
        for name, value in {'SCREEN_DRIVER_BUILD': self.said.get('build'), 'SCREEN_DRIVER_INSTALL': self.said.get('install'), **self.part('values')}.items():
            if value is not None: os.environ.setdefault(name, str(value))


def also_never(name):
    """Bans set in the environment, "tablet=fresh-start,fresh start; phone=...". They come on top of those in the file."""
    entries = [entry.partition('=') for entry in os.environ.get('SCREEN_DRIVER_NEVER', '').split(';')]
    return {x.strip() for device, _, what in entries if device.strip() == name for x in what.split(',') if x.strip()}


def allowed(serial, path, project):
    """The same during a run. A file that can't be read just then (it is being written) allows nothing: that is safe."""
    try: return Devices(project.folder).why_not(serial, path, project)
    except SystemExit as e: return f'devices.yaml is not in order: {e}'


def about(serial):
    """A name for a new device, and what it is."""
    get = lambda what: (ask(serial, 'shell', f'getprop {what}') or '').strip()
    size = re.findall(r'size: (\d+x\d+)', ask(serial, 'shell', 'wm size') or '')
    model = get('ro.boot.qemu.avd_name') or get('ro.kernel.qemu.avd_name') or get('ro.product.model') or 'device'
    return re.sub(r'\W+', '-', model).strip('-').lower(), f"{model}, Android {get('ro.build.version.release') or '?'}" + (f', {size[-1]}' if size else '')


def add_connected():
    """Writes down the devices that are connected and not in the file yet; makes the file when there is none. Gives
    their names."""
    devices = Devices()
    new = [s for s in connected() if not devices.known(s)]
    text = devices.file.read_text(encoding='utf8') if devices.file.exists() else START
    names, entries = set(devices.part('devices')), []
    for serial in new:
        name, what = about(serial)
        while name in names or name == 'all' or name in devices.part('groups'): name += '-2'
        names.add(name)
        entries.append(f"  {name}:    # {what}\n    serial: '{serial}'\n    has: []\n")
    last = re.findall(r'^(\w[^:\n]*):', text, re.M)[-1:]
    if entries and last != ['devices']:    # nothing is put in the wrong place
        raise SystemExit(f'{devices.file}: devices has to be the last part. To add there:\n' + ''.join(entries))
    if entries: text = re.sub(r'^devices:\s*\{\s*\}\s*$', 'devices:', text, flags=re.M).rstrip('\n') + '\n' + ''.join(entries)
    if entries or not devices.file.exists(): disk.write(devices.file, text, backup=True)    # a run going on reads it meanwhile
    return [devices.name(s) for s in new] and [Devices().name(s) for s in new]


def report(project):
    """What there is to test with, and what is missing, in words that say what to do about it."""
    devices, here = Devices(project.folder), connected()
    own = project.folder / 'devices.yaml'
    tests = sorted((project.folder / 'tests').glob('*.yaml'))
    lines = [f'DEVICES ({devices.file}' + ('' if devices.file.exists() else ', not there yet: run.py --setup makes it') + (f'; on top of it {own}' if own.exists() else '') + ')']
    known = [(name, next((s for s in devices.serials(name) if s in here), None)) for name in devices.part('devices')]
    for name, serial in known + [(s, s) for s in here if not devices.known(s)]:
        if not serial: lines.append(f'  {name}: not connected'); continue
        has = sorted(devices.all_of(serial, 'has'))
        out = {}
        for path in tests:
            why = devices.why_not(serial, path, project)
            if why: out.setdefault(why, []).append(path.stem)
        lines.append(f"  {name}: {len(tests) - sum(map(len, out.values()))} of {len(tests)} tests; has {', '.join(has) or 'nothing written down'}"
                     + ('' if devices.known(serial) else '; not in the file yet: run.py --setup'))
        lines += [f"    not {', '.join(names)}: {why}" for why, names in out.items()]
    if not here: lines.append('  none is connected: see README.md, "A real device" or "Emulators"')
    wanted = sorted({x for path in tests for x in needs(path, project).needs})
    if wanted: lines += ['', 'WHAT TESTS CAN NEED (a device gets it under "has" in the file, once a person said so)'] + [f"  {x}: {project.needs.get(x) or 'not explained in project.yaml'}" for x in wanted]
    missing = [f'{name}: {what}. Set it in the environment' + ('' if SECRET.search(name) else ', or under "values" in the file') for name, what in project.settings.items() if name not in os.environ]
    if not os.environ.get('SCREEN_DRIVER_INSTALL'): missing.append('install: the command that puts the app on a device, for --install. Not needed without it')
    if not os.environ.get('SCREEN_DRIVER_BUILD'): missing.append('build: the command that builds the app, for --build. Not needed without it')
    app = project.app_id()
    missing += [f'{app} is not installed on {devices.name(s)}' for s in here if 'package:' not in (ask(s, 'shell', f'pm path {app}') or '')]
    return '\n'.join([*lines, '', 'STILL MISSING', *(f'  {x}' for x in missing or ['nothing'])])
