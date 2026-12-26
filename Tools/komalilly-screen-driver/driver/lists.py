# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Which tests to run, and in what variations: named one by one, or in a list file (see README.md, "Lists of tests")."""
import glob
from dataclasses import asdict, dataclass, field
from pathlib import Path

from .valid import load

LIST = ('name', 'tests', 'devices', 'options', 'values', 'sideways', 'with')
ENTRY = ('values', 'sideways')
# which options a list (a config) may give, and their values, is for gather_flags.py to say (21 Dec): one this driver
# doesn't know is said there and left out, and the run goes on


@dataclass
class Job:
    """One test in one variation, on one device."""
    file: str
    values: dict = field(default_factory=dict)
    sideways: bool = False
    first: int = 1    # the step to start at
    kept: dict = field(default_factory=dict)    # what "save as" kept, when it starts further on
    so_far: dict = None    # what it came to before it was cut off or did not pass, for one that can go on from there (onward.py)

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
        self.sources = []    # [(where, {flag: value})] of each config, the weakest first: for gather_flags.py

    def add(self, asked):
        for name in asked:
            for file in self.files(name): self.one(file, {}, False, ())
        seen, once = set(), []
        for job in self.jobs:    # a test in two lists runs once, unless it differs
            if job.name not in seen: once.append(job); seen.add(job.name)
        self.jobs = once
        return self

    def configs(self, names):
        """--with: the flags and devices of these configs, in order; their tests are not run."""
        for name in names:
            for file in self.files(name): self.config(file, ())
        return self

    def config(self, file, chain, it=None):
        """A config's flags and devices; first those of the configs it names under "with", which it counts over."""
        if file in chain:
            self.wrong.append('the configs loop: ' + ' -> '.join(Path(f).stem for f in (*chain, file)))
            return
        if it is None:
            try: it = load(file)
            except Exception as e: self.wrong.append(f'{file}: it can not be read: {type(e).__name__}'); return
            if not is_list(it): self.wrong.append(f'{file}: it is a test, not a config: --with takes lists and files of options'); return
        self.keys(file, it)
        named = it.get('with') or []
        if not isinstance(named, list): self.wrong.append(f'{file}: "with" is a list of configs, as [base, emulators]'); named = []
        for name in named:
            for found in self.files(name): self.config(found, (*chain, file))
        devices = it.get('devices') or []
        self.devices += devices if isinstance(devices, list) else [devices]
        options = it.get('options') or {}
        if not isinstance(options, dict): self.wrong.append(f'{file}: options are written as "autopilot: true"'); options = {}
        self.options.update(options)
        self.sources.append((f'{Path(file).parent.name}/{Path(file).name}', options))

    def keys(self, file, it):
        for key in it:
            if key not in LIST: self.wrong.append(f'{file}: "{key}" means nothing in a list; there are {", ".join(LIST)}')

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
        if not is_list(it): self.jobs.append(Job(file, values, sideways)); return
        if file in inside: self.wrong.append(f'{file}: this list has itself in it'); return
        if not inside: self.config(file, (), it)    # of a list in a list only the tests count
        else: self.keys(file, it)
        own = it.get('values') or {}
        if not isinstance(it.get('tests', []), list): self.wrong.append(f'{file}: tests are a list, each with "- "'); return
        for entry in it.get('tests', []):
            name, more = next(iter(entry.items())) if isinstance(entry, dict) and entry else (entry, None)
            more = more or {}
            if not isinstance(name, str) or not isinstance(more, dict) or len(entry if isinstance(entry, dict) else 'x') != 1:
                self.wrong.append(f'{file}: {entry!r}: a test is written as "- name" or "- name: {{values: {{...}}}}"'); continue
            for key in more:
                if key not in ENTRY: self.wrong.append(f'{file}: {name}: "{key}" means nothing here; there are {", ".join(ENTRY)}')
            for found in self.files(name):
                self.one(found, {**own, **values, **(more.get('values') or {})},
                         bool(more.get('sideways', sideways or it.get('sideways'))), (*inside, file))


def is_list(it):
    """Whether a file is a list or a config, not a test: it has tests, or only options and other configs."""
    return isinstance(it, dict) and ('tests' in it or 'steps' not in it and ('options' in it or 'with' in it))
