# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The association (FRAME-PLAN.md, section 3): association.yaml says what a command line does, in action packages
(actions/NAME.py, do(a)). This reads it, finds what is wrong with it before anything is done, and follows it."""
import importlib
import importlib.util
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent.parent    # the run's code: its association.yaml and actions/
FILE = HERE / 'association.yaml'
DONE = 'done'    # what a package gives back when the command is done there, though its entry would go on
FLAGS = ('when', 'any', 'with', 'without')
KEYS = {*FLAGS, 'refuse', 'do', 'then'}


class Association:
    """association.yaml as it is; what is wrong with it in wrong, each in words that say where."""

    def __init__(self, path=FILE, flags=None, actions=None):
        """flags: the names of the command line's flags, to find those it doesn't know and those it leaves out.
        actions: the folder of the action packages."""
        self.path, self.actions, self.wrong = Path(path), Path(actions or HERE / 'actions'), []
        try: said = yaml.safe_load(self.path.read_text(encoding='utf8')) or {}
        except (OSError, yaml.YAMLError) as e: said = {}; self.wrong.append(f'{self.path} can not be read: {" ".join(str(e).split())}')
        if not isinstance(said, dict): said = {}; self.wrong.append(f'{self.path}: it is no list of "packages", "order" and "values"')
        self.packages = said.get('packages') or {}
        self.order = said.get('order') or []
        self.values = said.get('values') or []
        if not isinstance(self.packages, dict): self.wrong.append(f'{self.path}: "packages" are names, each with a list'); self.packages = {}
        if not isinstance(self.order, list): self.wrong.append(f'{self.path}: "order" is a list, each entry with "- "'); self.order = []
        for name, inside in self.packages.items():
            if not isinstance(inside, list): self.wrong.append(f'{self.path}: package {name}: a list of packages, as [a, b]')
        for number, entry in enumerate(self.order, 1):
            self.check(number, entry)
        for name in self.packages:
            try: self.flat([name])
            except ValueError as e: self.wrong.append(f'{self.path}: {e}')
        if flags is not None:
            used = {f for entry in self.order if isinstance(entry, dict) for key in FLAGS for f in entry.get(key) or []} | set(self.values)
            self.wrong += [f'{self.path}: there is no flag {f}' for f in sorted(used - set(flags))]
            self.wrong += [f'{self.path}: the flag {f} is in no entry and not under "values": what it does is nowhere' for f in sorted(set(flags) - used)]

    def check(self, number, entry):
        where = f'{self.path}, entry {number}'
        if not isinstance(entry, dict): self.wrong.append(f'{where}: an entry has "when", "do" and so on'); return
        for key in entry:
            if key not in KEYS: self.wrong.append(f'{where}: "{key}" means nothing here; there are {", ".join(sorted(KEYS))}')
        for key in FLAGS:
            if not isinstance(entry.get(key) or [], list): self.wrong.append(f'{where}: "{key}" is a list of flags, as [fixed, add]')
        if ('refuse' in entry) == ('do' in entry): self.wrong.append(f'{where}: it either refuses or does something, one of the two')
        if 'refuse' in entry and 'then' in entry: self.wrong.append(f'{where}: what is refused can not go on')
        if entry.get('then', 'go on') != 'go on': self.wrong.append(f'{where}: "then" can only be "go on"')
        if 'do' in entry:
            if not isinstance(entry['do'], list): self.wrong.append(f'{where}: "do" is a list of packages, as [build, install]'); return
            try: self.flat(entry['do'])
            except ValueError as e: self.wrong.append(f'{where}: {e}')

    def flat(self, names, chain=()):
        """The packages that names stand for, in order. A loop, or a name that is neither a package of its own nor an
        action, raises ValueError that says which."""
        found = []
        for name in names:
            if name in chain: raise ValueError(f'the packages loop: {" -> ".join([*chain, name])}')
            if name in self.packages: found += self.flat(self.packages[name] or [], (*chain, name))
            elif (self.actions / f'{module(name)}.py').exists(): found.append(name)
            else: raise ValueError(f'there is no package {name}: neither under "packages" nor actions/{module(name)}.py')
        return found

    def fitting(self, a, defaults):
        """The entries that fit the command line, as they come: up to the first that ends it."""
        for entry in self.order:
            given = lambda flags: [f for f in flags or [] if is_given(a, defaults, f)]
            if entry.get('when') and len(given(entry['when'])) < len(entry['when']): continue
            if entry.get('any') and not given(entry['any']): continue
            if entry.get('with') and not given(entry['with']): continue
            if entry.get('without') and given(entry['without']): continue
            yield entry
            if 'refuse' in entry or entry.get('then') != 'go on': return

    def call(self, name, a):
        """Calls one action package; what it gives back."""
        if self.actions == HERE / 'actions': return importlib.import_module(f'actions.{module(name)}').do(a)
        spec = importlib.util.spec_from_file_location(f'actions.{module(name)}', self.actions / f'{module(name)}.py')    # another folder: the self-tests'
        package = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(package)
        return package.do(a)

    def unused(self):
        """Action packages no entry calls: listed, never called."""
        called = {name for entry in self.order if isinstance(entry, dict) and isinstance(entry.get('do'), list) for name in self.flat(entry['do'])}
        there = {p.stem.replace('_', '-') for p in self.actions.glob('*.py') if p.stem != '__init__'}
        return sorted(there - called)


def module(name): return name.replace('-', '_')


def is_given(a, defaults, flag):
    """Whether a flag was given: it is not what it is without it."""
    return getattr(a, flag, defaults.get(flag)) != defaults.get(flag)


def defaults_of(parser):
    """Each flag as it is when it isn't given: what a command line with nothing on it gives (21 Dec: not the defaults
    argparse was told, which a list of tests doesn't have; then every command line looked as if tests were given)."""
    return vars(parser.parse_args([]))


def run(a, parser, path=FILE, actions=None):
    """Does what association.yaml says for this command line. Nothing at all when the file is not in order."""
    defaults = defaults_of(parser)
    it = Association(path, flags=defaults, actions=actions)
    if it.wrong: raise SystemExit('nothing was done: the association of flags and actions is not in order:\n' + '\n'.join(it.wrong))
    if getattr(a, 'explain', False):
        print(explain(it, a, defaults))
        if getattr(a, 'device', None):    # and what those devices are, and the quirks they would use (parts/quirks.py)
            import os
            from driver import project
            from driver.home import HOME
            from parts import quirks
            quirks.explain(a.device, project.find(a.project or os.environ.get('SCREEN_DRIVER_PROJECT'), HOME).resolve())
        return
    for entry in it.fitting(a, defaults):
        if 'refuse' in entry: raise SystemExit(entry['refuse'])
        for name in it.flat(entry['do']):
            if it.call(name, a) == DONE: return


def explain(it, a, defaults):
    """What this command line calls, as a flat list, without doing it."""
    lines = []
    for entry in it.fitting(a, defaults):
        if 'refuse' in entry: lines.append(f'refused: {entry["refuse"]}'); break
        lines.append(' -> '.join(it.flat(entry['do'])) + ('  (then goes on, unless it is done there)' if entry.get('then') == 'go on' else ''))
    unused = it.unused()
    return '\n'.join(lines + ([f'never called by any command line: {", ".join(unused)}'] if unused else []))


def check():
    """For --core-check: a snapshot with an association that is not in order can not run."""
    from parts import flags
    parser = flags.parser()
    wrong = Association(FILE, flags=defaults_of(parser)).wrong
    if wrong: raise SystemExit('the association of flags and actions is not in order: ' + ' | '.join(wrong))
