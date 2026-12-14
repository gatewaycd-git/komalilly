# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Whether the words the tests look for are words the app has, without a device: project.yaml says under "texts" in which
files of the app's source they are. A label that is in none of them can't be on the screen either."""
import ast
import difflib
import functools
import html
import inspect
import json
import os
import re
import re._parser as parser
from pathlib import Path

from . import steps
from .valid import NAME, load, several, text_of

NAMES = ('text', 'texts', 'then', 'until', 'field', 'label', 'below')    # options of steps that name something on screen
LOOKS = ('tap', 'reveal', 'until', 'find', 'has', 'fill', 'field')    # what a module's code looks for something with
ANY, START, END = 'any', 'start', 'end'    # besides single characters: any words at all, and the two ends of a label
PLACE = re.compile(r'%(?:\d+\$)?[sd]|\$\{[^}]*\}|\$\w+|\{\{?[^}]*\}\}?')    # where the app puts in a number or a name
MOST = 300    # ways to read one pattern
FEW = 3    # letters: fewer say nothing


# --- the app's texts


def texts_of(project):
    """(the texts in the files under "texts", what is wrong with that)."""
    found, wrong = [], []
    for asked in project.part('texts'):
        root, pattern = project.folder, str(asked)
        while pattern.startswith('../'): root, pattern = root.parent, pattern[3:]
        files = sorted(root.glob(pattern))
        if not files: wrong.append(f'{project.file}: texts: there is no file {asked}')
        for file in files:
            try: found += words_in(file)
            except Exception as e: wrong.append(f'{file} could not be read: {type(e).__name__}: {e}')
    return list(dict.fromkeys(x for x in found if len(re.findall(r'\w', x)) > 0)), wrong


def words_in(file):
    said = file.read_text(encoding='utf8')
    if file.suffix == '.xml':
        for x in re.findall(r'<(?:string|item)\b[^>]*>(.*?)</(?:string|item)>', said, re.S):
            yield re.sub(r'\\(.)', lambda m: ' ' if m[1] == 'n' else m[1], html.unescape(re.sub(r'<[^>]+>', '', x))).strip()
    elif file.suffix == '.json': yield from strings_in(json.loads(said))
    else:    # code: what stands in quotes, and between the tags of a web page
        for m in re.finditer(r'"((?:[^"\\\n]|\\.)+)"|\'((?:[^\'\\\n]|\\.)+)\'|>([^<>{}=;]+)<', said): yield html.unescape(m[1] or m[2] or m[3]).strip()


def strings_in(x):
    if isinstance(x, str): yield x
    elif isinstance(x, dict): yield from (s for v in x.values() for s in strings_in(v))
    elif isinstance(x, list): yield from (s for v in x for s in strings_in(v))


def pieces(text, place):
    """text as single characters, with ANY where something is put in."""
    out, at = [], 0
    for m in place.finditer(text): out += [*text[at:m.start()], ANY]; at = m.end()
    return [*out, *text[at:]]


# --- what a test's words can be on the screen


def ways(label):
    """Every way to read a label as a test writes it (see steps.rx); None when there are too many to tell."""
    label = str(label)
    if len(label) > 2 and label.startswith('/') and label.endswith('/'): return ways_of(NAME.sub('.+', label[1:-1]))
    if label.startswith('~'): return [pieces(label[1:], NAME)]
    return [[START, *pieces(label, NAME), END]]


def ways_of(pattern):
    """The same for a pattern: each of its alternatives, one by one."""
    try: return read(parser.parse(pattern))
    except (OverflowError, re.error): return None


def read(parsed):
    found = [[]]
    for kind, what in parsed:
        kind = str(kind)
        if kind == 'LITERAL': more = [[chr(what)]]
        elif kind == 'AT': more = [[START if 'BEGINNING' in str(what) else END if 'END' in str(what) else ANY]]
        elif kind == 'SUBPATTERN': more = read(what[-1])
        elif kind == 'BRANCH': more = [w for branch in what[1] for w in read(branch)]
        elif kind in ('MAX_REPEAT', 'MIN_REPEAT', 'POSSESSIVE_REPEAT'):
            least, most, inner = what
            more = read(inner)
            if most != 1: more = [[*w, ANY] for w in more] if least else [[ANY]]
            elif not least: more = [[], *more]
        elif kind in ('ASSERT', 'ASSERT_NOT'): more = [[]]
        else: more = [[ANY]]
        found = [a + b for a in found for b in more]
        if len(found) > MOST: raise OverflowError
    return found


def letters(way): return sum(len(c) == 1 and c.isalnum() for c in way)
def words(way): return ''.join('…' if c == ANY else c for c in way if c not in (START, END))


def fits(way, text):
    """Whether what is looked for can be this text of the app, whatever is put into either. At least half of its letters
    have to be the app's own: a text that is nothing but a name would fit everything."""
    open_start, open_end = way[:1] != [START], way[-1:] != [END]
    way = [c for c in way if c not in (START, END)]
    nothing = -1
    row = [0 if open_start or j == 0 else nothing for j in range(len(text) + 1)]
    for j, t in enumerate(text):    # something put in may be empty
        if t == ANY: row[j + 1] = max(row[j + 1], row[j])
    for w in way:
        new = [nothing] * (len(text) + 1)
        for j in range(len(text) + 1):
            best = new[j]
            if w == ANY: best = max(best, row[j], new[j - 1] if j else nothing)
            if j and text[j - 1] == ANY: best = max(best, new[j - 1], row[j], row[j - 1])
            if j and w == text[j - 1] != ANY and row[j - 1] != nothing: best = max(best, row[j - 1] + w.isalnum())
            new[j] = best
        row = new
        if max(row) == nothing: return False
    got = max(row) if open_end else row[-1]
    return got != nothing and got * 2 >= letters(way)


class Texts:
    def __init__(self, texts):
        self.plain = texts
        self.all = [pieces(t, PLACE) for t in texts]
        self.by_word = {}
        for n, t in enumerate(texts):
            for word in set(re.findall(r'\w{3,}', t)): self.by_word.setdefault(word.lower(), set()).add(n)

    @functools.cache
    def __contains__(self, way):
        shown = words(way)
        asked = re.findall(r'\w{3,}', shown)
        # only those that share a word with it can fit; the first and the last may be cut off in the test
        near = set().union(*(self.by_word.get(w.lower(), ()) for w in asked), *(
            those for w in asked[:1] + asked[-1:] for word, those in self.by_word.items() if w.lower() in word)) if asked else range(len(self.all))
        if any(fits(list(way), self.all[n]) for n in near): return True
        # a heading can be shown in capitals, or each word with one
        capitals = lambda t: [c.upper() if len(c) == 1 else c for c in t]
        each_word = lambda t: [c.upper() if len(c) == 1 and (n == 0 or t[n - 1] == ' ') else c for n, c in enumerate(t)]
        shown_as = capitals if shown.isupper() else each_word if shown.istitle() else None
        return bool(shown_as) and any(fits(list(way), shown_as(self.all[n])) for n in near)

    def like(self, shown):
        close = difflib.get_close_matches(shown.replace('…', ''), self.plain, 1, .6)
        return close[0] if close else None


# --- the words the tests look for


class Asked:
    """Every label in a project's tests, project.yaml and modules, and the words that are the tests' own."""

    def __init__(self, project):
        self.project = project
        self.labels = {}    # (the label, whether it is a pattern of code) -> [file:line]
        self.own = set()    # names of books and folders the tests bring along: the app shows them, but doesn't have them
        for file in [*project.folder.glob('tests/**/*.yaml'), project.file]:
            try: self.test(file, load(file) or {})
            except Exception: pass    # --check says what is wrong with it
        for file in [*project.folder.glob('modules/*.py'), project.folder / 'app.py']:
            if file.exists(): self.code(file)
        for path in project.folder.rglob('*'):
            if '__pycache__' not in path.parts: self.own |= {path.stem, path.name}
        self.own |= {os.environ[name] for name in project.settings if os.environ.get(name)}

    def test(self, file, said):
        self.file, self.lines_of = file, file.read_text(encoding='utf8').splitlines()
        for value in (said.get('values') or {}).values(): self.is_own(value)
        for part in ('steps', 'afterwards'):
            if isinstance(said.get(part), list): self.lines(said[part])
        for label in said.get('home') or []: self.label(label)
        for screen in said.get('screens') or []:
            for label in [*several(screen.get('see')), *several(screen.get('field'))]: self.label(label)
            self.lines(screen.get('do'))
        if file == self.project.file:
            for made in (said.get('steps') or {}).values(): self.lines(made.get('do'))

    def lines(self, lines):
        for line in lines or []:
            line = {line: None} if isinstance(line, str) else line
            name = next(iter(line))
            if name not in steps.STEPS: continue
            first = [p.name for p in inspect.signature(steps.STEPS[name]).parameters.values()][1]
            for key, value in line.items():
                key = first if key == name else key
                if key == 'do': self.lines(value)
                elif key == 'when':
                    for way in value: self.label(way.get('see')); self.lines(way.get('do'))
                elif key in NAMES: [self.label(x) for x in several(value)]
                elif key != 'check': self.is_own(value)

    def is_own(self, value):
        for x in strings_in(value):
            if text_of(x): self.own |= {x, *(part for piece in x.split('/') for part in (piece, piece.rpartition('.')[0]))}

    def label(self, label):
        if not text_of(str(label or '')): return
        at = [n for n, line in enumerate(self.lines_of, 1) if str(label) in line.replace('\\\\', '\\')] or [0]
        self.labels.setdefault((str(label), False), []).extend(f'{self.file}:{n}' for n in at)

    def code(self, file):
        tree = ast.parse(file.read_text(encoding='utf8'))
        inner = {id(n.value) for n in ast.walk(tree) if isinstance(n, ast.Expr)}    # what explains it
        found = {}
        for n in ast.walk(tree):
            if isinstance(n, ast.Constant) and isinstance(n.value, str) and n.value.startswith('^') and id(n) not in inner: found[id(n)] = n
            if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr in LOOKS:
                for x in [*(n.args if n.func.attr == 'has' else n.args[:1]), *(k.value for k in n.keywords if k.arg == 'expect')]:
                    if isinstance(x, ast.Constant) and isinstance(x.value, str): found[id(x)] = x
        # '^' + name + '$': only its beginning is here
        for x in found.values(): self.labels.setdefault((x.value, True), []).append(f'{file}:{x.lineno}')


def parts(way, names):
    """What the app may have put together: several texts with a dot between them, and names of the tests' own in a text."""
    inside = re.split(r'\s*·\s*', ''.join(c if len(c) == 1 else '\0' if c == ANY else '' for c in way))
    ends = [START] if way[:1] == [START] else [], [END] if way[-1:] == [END] else []
    found = [names.sub('\0', x) for x in inside if x.strip('\0 ')]
    return [[*ends[0], *(ANY if c == '\0' else c for c in x), *ends[1]] for x in found if re.search(r'\w', x)]


def check(project):
    """(how many labels were looked at, [{label, where, only one of several, like}], what is wrong with "texts")."""
    texts, wrong = texts_of(project)
    texts += project.map.words()
    if not texts: return 0, [], wrong or [f'{project.file}: there is nothing to compare the labels with: a map (run.py --map), or the files of the app its words are in ("texts")']
    texts, asked = Texts(texts), Asked(project)
    # words that are neither the app's nor the tests': Android's, for example
    others = [re.compile(steps.rx(x)) for x in project.part('other words')]
    own = Texts(list(asked.own))
    names = re.compile('|'.join(re.escape(x) for x in sorted(asked.own, key=len, reverse=True) if len(x) >= FEW and not NAME.search(x)) or '(?!)')
    missing, looked_at = [], 0
    for (label, is_code), where in asked.labels.items():
        found = ways_of(label) if is_code else ways(label)
        if found is None: continue
        found = [w for w in found if letters(w) >= FEW]
        if not found: continue
        looked_at += 1
        known = lambda w: tuple(w) in texts or tuple(w) in own or any(x.search(words(w)) for x in others)
        gone = [w for w in found if not known(w) and not all(known(x) for x in parts(w, names))]
        for w in {words(w): w for w in gone}.values():
            missing.append({'label': words(w), 'where': list(dict.fromkeys(where)), 'one of several': len(gone) < len(found), 'like': texts.like(words(w))})
    return looked_at, missing, wrong
