# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Reads test files, and finds what is wrong with them before any device is touched."""
import functools
import inspect
import os
import re
from pathlib import Path

import yaml

from . import modules, onward, steps

WORDS = ('check', 'save as', 'optional', onward.ALWAYS)    # what any step can have besides its own options
TOP = ('name', 'needs', 'values', 'steps', 'afterwards', 'one device at a time', onward.ALONE, 'flags')    # flags: see gather_flags.py
PATTERNS = ('text', 'texts', 'then', 'until', 'field')    # options that name something on screen
NUMBERS = ('n', 'seconds', 'times', 'within', 'number')
NAME = re.compile(r'\$\{([^}]+)\}')


class Reader(yaml.SafeLoader):
    """YAML where the same key twice is a mistake; on its own it silently forgets the first."""


def one_of_each(reader, node):
    keys = [reader.construct_object(k) for k, _ in node.value]
    twice = next((k for k in keys if keys.count(k) > 1), None)
    if twice is not None: raise yaml.MarkedYAMLError(problem=f'"{twice}" is there twice', problem_mark=node.start_mark)
    return reader.construct_mapping(node, deep=True)


Reader.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, one_of_each)


@functools.lru_cache(maxsize=None)    # a test edited during a run changes the next run, not this one
def load(path): return read(path)


def read(path): return yaml.load(Path(path).read_text(encoding='utf8'), Reader)


class needs:
    """What a device must have for a test: what it says itself ("needs"), and what its steps need, also those in the files
    it runs. With the names of all its files and steps, as one of those may be forbidden on a device."""

    def __init__(self, path, project):
        self.needs, self.names, self.steps = set(), set(), set()
        self.file(Path(path))

    def file(self, path):
        if path.stem in self.names: return
        self.names.add(path.stem)
        try: test = load(path)
        except Exception: return    # it isn't done anywhere, see mistakes()
        if not isinstance(test, dict): return
        own = test.get('needs') or []
        self.needs |= set(own if isinstance(own, list) else [own])
        self.lines([*(test.get('steps') or []), *(test.get('afterwards') or [])], path)

    def lines(self, lines, path):
        for line in lines or []:
            line = {line: None} if isinstance(line, str) else line
            name = next(iter(line))
            do = steps.STEPS.get(name)
            self.steps.add(name)
            need = getattr(do, 'needs', None)
            if callable(need):
                try: need = need(line)
                except Exception: need = modules.PART    # nobody knows what it would touch there: on no device
            if need: self.needs.add(need)
            self.lines(getattr(do, 'made_of', None), path)
            if name == 'run': self.file(path.parent / str(line[name]))
            self.lines(line.get('do'), path)
            for way in line.get('when') or []: self.lines(way['do'], path)


def several(x): return x if isinstance(x, list) else [x] if x else []
def text_of(x): return isinstance(x, str) and x.strip()


def mistakes(path, project, given=()):
    """What is wrong with a test file and the files it runs, as lines that say where."""
    return list(dict.fromkeys(File(Path(path), set(given), (), project).mistakes()))


class File:
    def __init__(self, path, known, inside, project):
        self.project = project
        self.path, self.known, self.inside = path, known, (*inside, path)    # known: the ${names} that have a value by now

    def mistakes(self):
        try: test = load(self.path)
        except OSError: yield f'{self.path}: there is no such file'; return
        except (yaml.YAMLError, UnicodeDecodeError) as e: yield f"{self.path}: {' '.join(str(e).split())}"; return
        if not isinstance(test, dict): yield f'{self.path}: a test has a name and steps (see README.md)'; return
        for key in test:
            if key not in TOP: yield f'{self.path}: "{key}" means nothing here; there are {", ".join(TOP)}'
        if not test.get('name'): yield f'{self.path}: it has no name'
        if not test.get('steps'): yield f'{self.path}: it has no steps'
        if not isinstance(test.get(onward.ALONE, False), bool): yield f'{self.path}: "{onward.ALONE}" is true or false'
        elif not onward.stands(test) and any(onward.always(x) for x in several(test.get('steps'))):
            yield f'{self.path}: "{onward.ALWAYS}" means something only with "{onward.ALONE}: true" at the top'
        for x in several(test.get('needs')):
            if x not in self.project.needs: yield f'{self.path}: needs: "{x}" is not explained in project.yaml under "needs"; there are {", ".join(self.project.needs) or "none"}'
        values = test.get('values') or {}
        if not isinstance(values, dict): yield f'{self.path}: values are written as "name: value"'; return
        self.known |= set(values)
        # a value is worked out where it is used: it can have something in it that a step keeps before that
        kept = {x['save as'] for x in test.get('steps') or [] if isinstance(x, dict) and x.get('save as')} - self.known
        self.known |= kept
        for key, value in values.items(): yield from self.names(value, f'value {key}')
        self.known -= kept
        yield from self.lines(test.get('steps'), 'step')
        yield from self.lines(test.get('afterwards'), 'afterwards')

    def lines(self, lines, where):
        if lines is not None and not isinstance(lines, list): yield f'{self.path}: {where}: steps are a list, each with "- "'; return
        for n, line in enumerate(lines or [], 1): yield from self.line(line, f'{where} {n}')

    def line(self, line, where):
        if not isinstance(line, (str, dict)) or not line: yield f'{self.path}: {where}: this is no step: {line!r}'; return
        line = {line: None} if isinstance(line, str) else dict(line)
        name = next(iter(line))
        given = line.pop(name)
        where = f'{where} ({name})'
        if name not in steps.STEPS: yield f'{self.path}: {where}: ' + (modules.why_not(name) or self.project.why_no_step(name) or f'no step is called "{name}"'); return
        _, first, *others = inspect.signature(steps.STEPS[name]).parameters.values()
        options = {p.name.replace('_', ' '): p for p in others if p.kind != p.VAR_KEYWORD}
        if first.name != '_' and first.default is first.empty and given is None: yield f'{self.path}: {where}: it needs a value after the colon'
        for key in line:
            if key not in options and key not in WORDS:
                yield f'{self.path}: {where}: it has no "{key}"; there are {", ".join([*options, *WORDS])}'
        for key, p in options.items():
            if p.default is p.empty and key not in line: yield f'{self.path}: {where}: it needs "{key}"'
        for key, value in {first.name: given, **line}.items():
            if key not in ('do', 'when'): yield from self.value(key, value, where)
        if name == 'push' and given and not NAME.search(str(given)) and not (self.project.folder / str(given)).exists():
            yield f'{self.path}: {where}: there is no file {given} in {self.project.folder}'
        if name == 'mostly' and not re.fullmatch(r'#[0-9a-fA-F]{6}|.*\$\{.*', str(given)): yield f'{self.path}: {where}: a colour is written as "#1e3c82"'
        if name == 'run' and given: yield from self.included(self.path.parent / str(given), where)
        yield from self.lines(line.get('do'), where + ', do')
        yield from self.ways(line.get('when'), where)
        if line.get('save as'): self.known.add(line['save as'])

    def included(self, path, where):
        if path in self.inside: yield f'{self.path}: {where}: {path} runs itself'
        else: yield from File(path, self.known, self.inside, self.project).mistakes()

    def ways(self, when, where):
        for way in when or []:
            if not isinstance(way, dict) or set(way) != {'see', 'do'}: yield f'{self.path}: {where}: each "when" has "see" and "do"'; continue
            yield from self.value('text', way['see'], where)
            yield from self.lines(way['do'], where + ', do')

    def value(self, key, value, where):
        yield from self.names(value, where)
        for x in value if isinstance(value, list) else [value]:
            if NAME.search(str(x)) or x is None: continue
            if key in PATTERNS:
                try: re.compile(steps.rx(x))
                except re.error as e: yield f'{self.path}: {where}: {x} is no pattern: {e}'
            if key in NUMBERS and not isinstance(x, (int, float)): yield f'{self.path}: {where}: {x!r} should be a number'

    def names(self, value, where):
        """The ${names} in a value that nothing gives a value to."""
        for x in NAME.findall(str(value)):
            name, has_other, _ = x.partition(':-')
            if not has_other and name not in self.known and name not in os.environ:
                # what it is comes from project.yaml; nothing is kept in a file, as it may be a password
                what = self.project.settings.get(name)
                yield f'{self.path}: {where}: {name} is not set; give it in the environment' + (f' ({what})' if what else '')
