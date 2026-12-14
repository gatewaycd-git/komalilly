# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A project's folder: project.yaml, its tests, and app.py where project.yaml isn't enough."""
import importlib.util
import inspect
import os
import re
import sys
from pathlib import Path

from . import modules, steps
from .atlas import Atlas
from .app import App
from .droid import Stuck
from .valid import NAME, File, load, text_of

# what the driver's own steps need, see steps.step()
NEEDS = {'an app that may be cleared': "the app there may lose its data: nobody's account, books or settings are in it",
         'test server': 'the app there uses a server on which things may be changed and deleted'}
KEYS = {'name': str, 'app': str, 'home': list, 'screens': list, 'notices': dict, 'steps': dict, 'settings': dict, 'needs': dict, 'advice': dict,
        'texts': list, 'other words': dict}
SCREEN = ('name', 'see', 'field', 'do', 'anywhere', 'start')


class Project:
    """project.yaml, read and checked. Only the app's ID has to be in it."""

    def __init__(self, folder):
        self.folder = Path(folder).resolve()
        self.file = self.folder / 'project.yaml'
        if not self.file.exists(): raise SystemExit(f'there is no project.yaml in {self.folder} (run.py --new FOLDER makes one)')
        try: found = load(self.file) or {}
        except Exception as e: raise SystemExit(f"{self.file}: {' '.join(str(e).split())}")
        self.said = found if isinstance(found, dict) else {}
        self.settings = self.part('settings')    # what it needs from the environment: {name: what it is}
        self.screens, self.home = self.part('screens'), self.part('home')
        self.look_at_modules()
        self.notices, self.advice = self.part('notices'), self.part('advice')
        self.app = App
        self.out_of_order = ''    # why its app.py can't be used: only the tests that need something of it fail
        if (self.folder / 'app.py').exists(): self.app = self.python()
        self.macros = self.part('steps')
        self.map = Atlas(self.folder / 'map.yaml')
        for name, it in self.macros.items():
            if isinstance(it, dict) and isinstance(it.get('do'), list): steps.STEPS[name] = macro(name, it)

    def look_at_modules(self):
        """Takes the modules there are, and those that were changed since; what became of these, a line for each."""
        told = modules.load(modules.OWN, self.folder / 'modules')
        self.needs = {**NEEDS, **modules.NEEDS, **self.part('needs')}    # what its tests can need of a device: {name: what it is}
        return told

    def part(self, key):
        found = self.said.get(key)
        return found if isinstance(found, KEYS[key]) else KEYS[key]()

    def python(self):
        """Its app.py: steps with @step, and a class App when it has screens of its own."""
        sys.path.insert(0, str(self.folder))
        file, before = self.folder / 'app.py', dict(steps.STEPS)
        self.out_of_order = modules.trial(file, may_replace=True)
        if not self.out_of_order:
            spec = importlib.util.spec_from_file_location('project_app', file)
            module = importlib.util.module_from_spec(spec)
            try: spec.loader.exec_module(module)
            except (Exception, SystemExit) as e: self.out_of_order = modules.tell_of(e)
        if self.out_of_order:
            steps.STEPS.clear(); steps.STEPS.update(before)
            return without(self.out_of_order)
        own = getattr(module, 'App', App)
        return own if inspect.isclass(own) and issubclass(own, App) else App

    def why_no_step(self, name):
        file = self.folder / 'app.py'
        if self.out_of_order and name in modules.steps_in(file): return f'it is in {file}, which is out of order: {self.out_of_order}'
        return None

    def app_id(self):
        def put(m):
            name, _, otherwise = m[1].partition(':-')
            return os.environ.get(name, otherwise)
        return NAME.sub(put, self.said.get('app') or '')

    def mistakes(self):
        """What is wrong with project.yaml, as lines that say where."""
        for key, value in self.said.items():
            if key not in KEYS: yield f'{self.file}: "{key}" means nothing here; there are {", ".join(KEYS)}'
            elif not isinstance(value, KEYS[key]): yield f'{self.file}: {key} should be a {({str: "text", list: "list", dict: "group of names"})[KEYS[key]]}'
        if not self.app_id(): yield f'{self.file}: it needs the ID of the app ("app: com.example.notes")'
        given = File(self.file, set(self.settings), (), self)
        for label in self.home: yield from given.value('text', label, 'home')
        for n, screen in enumerate(self.screens, 1):
            where = f'screen {n}'
            if not isinstance(screen, dict) or 'name' not in screen: yield f'{self.file}: {where}: a screen has a name'; continue
            where = f"screen \"{screen['name']}\""
            for key in screen:
                if key not in SCREEN: yield f'{self.file}: {where}: "{key}" means nothing here; there are {", ".join(SCREEN)}'
            if not screen.get('see') and not screen.get('field'): yield f'{self.file}: {where}: it needs "see" or "field", to be recognised by'
            yield from given.value('text', screen.get('see'), where)
            yield from given.value('text', screen.get('field'), where)
            yield from given.lines(screen.get('do'), where + ', step')
        if self.said.get('notices') and (not isinstance(self.notices.get('tags'), list) or not text_of(self.notices.get('pattern'))):
            yield f'{self.file}: notices: it needs "tags", a list, and "pattern", with the message in brackets'
        for what, patterns in (('notices', [self.notices.get('pattern')]), ('advice', self.advice)):
            for pattern in patterns:
                try: re.compile(str(pattern or ''))
                except re.error as e: yield f'{self.file}: {what}: {pattern} is no pattern: {e}'
        for name, it in self.macros.items():
            if not isinstance(it, dict) or not it.get('do'): yield f'{self.file}: step "{name}" needs "do", the steps it is made of'; continue
            for key in it:
                if key not in ('do', 'with'): yield f'{self.file}: step "{name}": "{key}" means nothing here; there are do, with'
            known = {'value', *(it.get('with') or {}), *self.settings}
            yield from File(self.file, known, (), self).lines(it['do'], f'step "{name}"')


def without(why):
    """The driver's own App, for a project whose app.py is out of order: what a module misses of it says so."""
    class Plain(App):
        def __getattr__(self, name): raise AttributeError(f'there is no {name}: app.py is out of order: {why}')
    return Plain


def macro(name, it):
    """A step made of others: "with" are its options, each with what it is when not given (nothing: it has to be)."""
    options = it.get('with') or {}
    if isinstance(options, list): options = dict.fromkeys(options)

    def done(d, value, **given):
        own = {'value': value, **{k: given.get(k.replace(' ', '_'), was) for k, was in options.items()}}
        before = dict(d.test.values)
        d.test.values.update({k: v for k, v in own.items() if v is not None})
        try: d.test.run(it['do'])
        finally:
            for k in own:    # what its steps kept with "save as" stays
                if k in before: d.test.values[k] = before[k]
                else: d.test.values.pop(k, None)

    P = inspect.Parameter
    needs = '${value}' in str(it['do'])
    done.made_of = it['do']    # for what it needs
    done.__signature__ = inspect.Signature([
        P('d', P.POSITIONAL_OR_KEYWORD), P('value' if needs else '_', P.POSITIONAL_OR_KEYWORD),
        *(P(k.replace(' ', '_'), P.KEYWORD_ONLY, default=P.empty if was is None else was) for k, was in options.items())])
    return done


def find(asked, beside):
    """The project to run: the folder asked for, the one this is started in, or the only one in projects."""
    if asked:
        near = [p for p in (Path(asked), beside / 'projects' / asked) if (p / 'project.yaml').exists()]
        return near[0] if near else Path(asked)    # which says what is wrong with it
    if Path('project.yaml').exists(): return Path('.')
    here = sorted(p.parent for p in (beside / 'projects').glob('*/project.yaml'))
    if len(here) == 1: return here[0]
    raise SystemExit('say which project with --project' + (': ' + ', '.join(p.name for p in here) if here else '; run.py --new FOLDER makes one'))


NEW = {
    'project.yaml': '''# What the screen driver has to know about the app. README.md of the driver explains it all, under "Your own project".
name: My app
app: ${APP_ID:-com.example.myapp}

# Labels that are only all on screen when the app is at its start. With this, every test finds home by itself.
home: [Home]

# Screens that need something else than the back button to get away from, or that come before home.
screens: []
#  - name: the welcome page
#    see: Get started
#    start: true              # where a fresh install begins
#  - name: a tip
#    see: /^(Got it|OK)$/
#    anywhere: true           # can come up over any screen
#    do: [tap: /^(Got it|OK)$/]

# Your own steps, made of others. ${value} is what is after the colon.
steps: {}
#  log in:
#    with: {password: }
#    do:
#      - fill: Name
#        value: ${value}
#      - fill: Password
#        value: ${password}
#        secret: true
#      - tap: Log in
#        then: Home
''',
    'tests/first.yaml': '''name: The app opens
steps:
  - start point
  - picture: opened
    # run.py --look prints the labels on the screen; check for some of them here
  - see: [Home]
    check: the first page is there
''',
}


def make(folder):
    """A new project to start from."""
    folder = Path(folder)
    if (folder / 'project.yaml').exists(): raise SystemExit(f'{folder} has a project.yaml already')
    for name, text in NEW.items():
        (folder / name).parent.mkdir(parents=True, exist_ok=True)
        (folder / name).write_text(text, encoding='utf8')
    print(f'made {folder / "project.yaml"} and {folder / "tests" / "first.yaml"}: put the ID of your app in the first')
