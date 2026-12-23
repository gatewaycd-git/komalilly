# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The association (FRAME-PLAN.md, section 3): association.yaml says what a command line does, in action packages
(actions/NAME.py, do(a)). This reads it, finds what is wrong with it before anything is done, and follows it.

association.yaml and actions/ are not part of the core (owner, 21 Dec; step 3 had put them there): they are read from
the driver's own folder whichever core runs, and each package can change by itself. What a package may use of the
core is a format of its own, "actions" (SPEAKS below): a package that speaks another version of it than this core is
refused before it is called, and nothing is done. A package that says nothing speaks version 1."""
import ast
import hashlib
import importlib
import importlib.util
import os
import sys
from pathlib import Path

import yaml

import frame
from driver.home import HOME

SPEAKS = {'actions': 1, 'flags': 1}    # frame.py: what this core offers an action package; how it calls gather_flags.py
HERE = HOME    # the driver's own folder: its association.yaml and actions/, whichever core runs
FILE = HERE / 'association.yaml'
DONE = 'done'    # what a package gives back when the command is done there, though its entry would go on
FLAGS = ('when', 'any', 'with', 'without')
KEYS = {*FLAGS, 'refuse', 'do', 'then'}
GO_ON = 'go on'    # a package's "when one fails": the others of its list are done all the same; otherwise they are not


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
            if isinstance(inside, dict):
                if not isinstance(inside.get('do'), list) or set(inside) - {'do', 'when one fails'}: self.wrong.append(f'{self.path}: package {name}: it has "do", a list of packages, and "when one fails"')
                if inside.get('when one fails', 'stop') not in ('stop', GO_ON): self.wrong.append(f'{self.path}: package {name}: "when one fails" is "stop" or "{GO_ON}"')
            elif not isinstance(inside, list): self.wrong.append(f'{self.path}: package {name}: a list of packages, as [a, b]')
        for number, entry in enumerate(self.order, 1):
            self.check(number, entry)
        for name in self.packages:
            try: self.flat([name])
            except ValueError as e: self.wrong.append(f'{self.path}: {e}')
        for name in sorted(self.named()):
            why = self.misfit(name)
            if why: self.wrong.append(f'{self.path}: {why}')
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
            if name in self.packages: found += self.flat(self.inside(name), (*chain, name))
            elif (self.actions / f'{module(name)}.py').exists(): found.append(name)
            else: raise ValueError(f'there is no package {name}: neither under "packages" nor actions/{module(name)}.py')
        return found

    def inside(self, name):
        """The list a package's name stands for."""
        said = self.packages[name]
        said = said.get('do') if isinstance(said, dict) else said
        return said if isinstance(said, list) else []

    def goes_on(self, name):
        """Whether the others of this package's list are done when one of them fails."""
        return isinstance(self.packages[name], dict) and self.packages[name].get('when one fails') == GO_ON

    def do(self, names, a, failed, on=False):
        """Calls what names stand for, in order; DONE when the command is done there. One that fails (SystemExit with
        words or a number) stops the rest, up to a package that says "when one fails: go on" (on): there it is said,
        kept in failed, and the next one is done. A package's own rule holds for its own list only."""
        for name in names:
            try:
                if name in self.packages: ended = self.do(self.inside(name), a, failed, self.goes_on(name))
                else: ended = self.call(name, a)
            except SystemExit as e:
                if not on or not e.code: raise
                print(f'{name} failed, the rest goes on: {e.code}', flush=True)
                failed.append(name)
                continue
            if ended == DONE: return DONE

    def short_of(self, names):
        """What a package needs from one before it (its NEEDS) and none of them hands on (their GIVES), in words."""
        given, wrong = set(), []
        for name in names:
            says = lambda what: said_in(self.actions / f'{module(name)}.py', what)
            wrong += [f'the action {name} needs "{x}", which no action before it hands on' for x in says('NEEDS') if x not in given]
            given |= set(says('GIVES'))
        return wrong

    def named(self):
        """Every action package that an entry or a package calls."""
        found = set()
        for names in [*(e['do'] for e in self.order if isinstance(e, dict) and isinstance(e.get('do'), list)), *map(self.inside, self.packages)]:
            try: found |= set(self.flat(names if isinstance(names, list) else []))
            except ValueError: pass    # said already
        return found

    def misfit(self, name):
        """Why an action package can't be used with this core, or ''."""
        try: wrong = frame.differs(frame.speaks(self.actions / f'{module(name)}.py'), SPEAKS)
        except (OSError, SyntaxError, ValueError) as e: return f'the action {name} can not be read: {type(e).__name__}: {e}'
        return f'the action {name} speaks other formats than this core ({wrong}, its against the core\'s)' if wrong else ''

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
        if self.actions == HERE / 'actions':
            package_of(self.actions)
            return importlib.import_module(f'actions.{module(name)}').do(a)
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


def said_in(path, what):
    """The names an action package lists under NEEDS (what one before it has to have put on the command line's object
    a) or GIVES (what it puts there for those after it), read without running it."""
    for node in ast.parse(Path(path).read_bytes(), str(path)).body:
        if isinstance(node, ast.Assign) and any(getattr(t, 'id', '') == what for t in node.targets): return tuple(ast.literal_eval(node.value))
    return ()


def package_of(folder):
    """The actions package, from the driver's folder: a core snapshot has none of its own, and the packages import
    each other as actions.NAME."""
    found = sys.modules.get('actions')
    if found is not None and [str(Path(p).resolve()) for p in getattr(found, '__path__', [])] == [str(Path(folder).resolve())]: return found
    for name in [n for n in sys.modules if n == 'actions' or n.startswith('actions.')]: del sys.modules[name]
    spec = importlib.util.spec_from_file_location('actions', Path(folder) / '__init__.py', submodule_search_locations=[str(folder)])
    found = importlib.util.module_from_spec(spec)
    sys.modules['actions'] = found
    spec.loader.exec_module(found)
    return found


def versions(folder=None):
    """{action: version} of the packages there are, for what a run writes down at its start."""
    folder = Path(folder or HERE / 'actions')
    return {p.stem.replace('_', '-'): hashlib.sha256(p.read_bytes()).hexdigest()[:12] for p in sorted(folder.glob('*.py')) if p.stem != '__init__'}


def is_given(a, defaults, flag):
    """Whether a flag was given: it is not what it is without it."""
    return getattr(a, flag, defaults.get(flag)) != defaults.get(flag)


def defaults_of(parser):
    """Each flag as it is when it isn't given: what a command line with nothing on it gives (21 Dec: not the defaults
    argparse was told, which a list of tests doesn't have; then every command line looked as if tests were given)."""
    return vars(parser.parse_args([]))


def run(a, parser, path=FILE, actions=None):
    """Does what association.yaml says for this command line. Nothing at all when the file is not in order."""
    from driver import home
    try: getattr(a, 'core_check', False) or home.formats()    # the run's own packages (running/): nothing works without them, so said before anything is done. A core says it itself (core.check)
    except (OSError, ValueError, SyntaxError) as e: raise SystemExit(f"nothing was done: the run's own packages can not be used: {e}") from None
    defaults = defaults_of(parser)
    it = Association(path, flags=defaults, actions=actions)
    if it.wrong: raise SystemExit('nothing was done: the association of flags and actions is not in order:\n' + '\n'.join(it.wrong))
    fitting = list(it.fitting(a, defaults))
    short = it.short_of([name for entry in fitting for name in it.flat(entry.get('do') or [])])
    if short: raise SystemExit('nothing was done: ' + '; '.join(short))
    if getattr(a, 'explain', False):
        print('\n'.join([explain(it, a, defaults), *flags_from(a)]))
        if getattr(a, 'device', None):    # and what those devices are, and the quirks they would use (parts/quirks.py)
            from driver import project
            from driver.home import HOME
            from parts import quirks
            quirks.explain(a.device, project.find(a.project or os.environ.get('SCREEN_DRIVER_PROJECT'), HOME).resolve())
        return
    failed = []
    for entry in it.fitting(a, defaults):    # looked at again after each: --resume of a run that is gone becomes --again
        if 'refuse' in entry: raise SystemExit(entry['refuse'])
        if it.do(entry['do'], a, failed) == DONE: break
    if failed: raise SystemExit(f'did not all work: {", ".join(failed)}')


def explain(it, a, defaults):
    """What this command line calls, as a flat list with the version of each, without doing it."""
    lines, version = [], versions(it.actions)
    for entry in it.fitting(a, defaults):
        if 'refuse' in entry: lines.append(f'refused: {entry["refuse"]}'); break
        lines.append(' -> '.join(f'{name} {version[name]}' for name in it.flat(entry['do'])) + ('  (then goes on, unless it is done there)' if entry.get('then') == 'go on' else ''))
    unused = it.unused()
    return '\n'.join(lines + ([f'never called by any command line: {", ".join(unused)}'] if unused else []))


def flags_from(a):
    """For --explain: what the flags come to, each with where it is from: the command line, a config, a test."""
    from driver import project
    from driver.home import outside
    from driver.lists import Lists
    gather = outside('gather_flags')
    if not hasattr(gather, 'explain'): return []    # an older one: nothing depends on this
    sources, tests, wrong = [], [], []
    if a.tests or getattr(a, 'configs', None):
        try: folder = project.find(a.project or os.environ.get('SCREEN_DRIVER_PROJECT'), HOME).resolve()
        except SystemExit as e: return [*gather.explain(a, [], []), f'the lists and configs were not read: {e}']
        lists = Lists(folder).add(a.tests)
        configs = Lists(folder).configs(getattr(a, 'configs', None) or [])
        sources, tests, wrong = lists.sources + configs.sources, lists.jobs, lists.wrong + configs.wrong
    return [*gather.explain(a, sources, [(job.name, job.file) for job in tests]), *dict.fromkeys(wrong)]


def check():
    """For --core-check: a snapshot with an association that is not in order can not run."""
    from driver.home import outside
    parser = outside('gather_flags').parser()
    wrong = Association(FILE, flags=defaults_of(parser)).wrong
    if wrong: raise SystemExit('the association of flags and actions is not in order: ' + ' | '.join(wrong))
