# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Which tests to run, and in what variations: named one by one, or in a list file (see README.md, "Lists of tests")."""
import glob
from dataclasses import asdict, dataclass, field
from pathlib import Path

from .valid import load, mistakes

LIST = ('name', 'tests', 'devices', 'options', 'values', 'sideways')
ENTRY = ('values', 'sideways')
OPTIONS = ('autopilot', 'fast', 'stay', 'sideways', 'restart', 'app')


@dataclass
class Job:
    """One test in one variation, on one device."""
    file: str
    values: dict = field(default_factory=dict)
    sideways: bool = False
    first: int = 1    # the step to start at
    kept: dict = field(default_factory=dict)    # what "save as" kept, when it starts further on

    @property
    def name(self):
        """What it is called in the results: "missing-file (Continuous, sideways)"."""
        differs = [str(v) for v in self.values.values()] + ['sideways'] * self.sideways
        return Path(self.file).stem + (f" ({', '.join(differs)})" if differs else '')

    def test(self):
        """What is in its file. One that is in no order still has a name, and no steps."""
        try: test = load(self.file)
        except Exception: test = None
        test = test if isinstance(test, dict) else {}
        steps = test.get('steps')
        return {**test, 'name': str(test.get('name') or Path(self.file).stem), 'steps': steps if isinstance(steps, list) else []}

    def alone(self): return bool(self.test().get('one device at a time'))
    def title(self): return self.test()['name']
    def told(self): return {k: v for k, v in asdict(self).items() if k in ('file', 'values', 'sideways')}


class Lists:
    """Takes the names given and finds the tests in them, with what is wrong in "wrong"."""

    def __init__(self, folder):
        self.folder, self.wrong, self.jobs = folder, [], []
        self.devices, self.options = [], {}

    def add(self, asked):
        for name in asked:
            for file in self.files(name): self.one(file, {}, False, ())
        seen, once = set(), []
        for job in self.jobs:    # a test in two lists runs once, unless it differs
            if job.name not in seen: once.append(job); seen.add(job.name)
        self.jobs = once
        return self

    def files(self, name):
        """A file as it is, or by its name in the project: "replaced-file", "tests/m*.yaml", "all", or a list's name."""
        if name == 'all': name = 'tests/*.yaml'
        places = [name, str(self.folder / name), str(self.folder / 'lists' / f'{name}.yaml'), str(self.folder / 'tests' / f'{name}.yaml')]
        # PowerShell hands over tests/*.yaml as it is
        found = next((f for f in (sorted(p for p in glob.glob(x) if Path(p).is_file()) for x in places) if f), None)
        if not found: self.wrong.append(f'there is no test or list called "{name}" in {self.folder}')
        return [str(Path(f).resolve()) for f in found or []]

    def one(self, file, values, sideways, inside):
        try: it = load(file)
        except Exception: it = None    # what is wrong is said with the other mistakes
        if not isinstance(it, dict) or 'tests' not in it: self.jobs.append(Job(file, values, sideways)); return
        if file in inside: self.wrong.append(f'{file}: this list has itself in it'); return
        for key in it:
            if key not in LIST: self.wrong.append(f'{file}: "{key}" means nothing in a list; there are {", ".join(LIST)}')
        options = it.get('options') or {}
        if not isinstance(options, dict): self.wrong.append(f'{file}: options are written as "autopilot: true"'); options = {}
        for key in options:
            if key not in OPTIONS: self.wrong.append(f'{file}: there is no option "{key}"; there are {", ".join(OPTIONS)}')
        if not inside:    # of a list in a list only the tests count
            devices = it.get('devices') or []
            self.devices += devices if isinstance(devices, list) else [devices]
            self.options.update(options)
        own = it.get('values') or {}
        if not isinstance(it['tests'], list): self.wrong.append(f'{file}: tests are a list, each with "- "'); return
        for entry in it['tests']:
            name, more = next(iter(entry.items())) if isinstance(entry, dict) and entry else (entry, None)
            more = more or {}
            if not isinstance(name, str) or not isinstance(more, dict) or len(entry if isinstance(entry, dict) else 'x') != 1:
                self.wrong.append(f'{file}: {entry!r}: a test is written as "- name" or "- name: {{values: {{...}}}}"'); continue
            for key in more:
                if key not in ENTRY: self.wrong.append(f'{file}: {name}: "{key}" means nothing here; there are {", ".join(ENTRY)}')
            for found in self.files(name):
                self.one(found, {**own, **values, **(more.get('values') or {})},
                         bool(more.get('sideways', sideways or it.get('sideways'))), (*inside, file))

    def mistakes(self, project, given):
        """What is wrong with the lists and all their tests. given: the values from the command line."""
        yield from self.wrong
        for job in self.jobs: yield from mistakes(job.file, project, {*given, *job.values})
