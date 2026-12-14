# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A project's map.yaml: the pages of the app, how to get to each, the words on it, and names for what has none. The app
itself is never changed for it. Tests use a page with "open page: its name", and such a name like any other label."""
import re
from pathlib import Path

import yaml

from .steps import rx

ABOUT = '''# The map of the app, written by run.py --map and --sanity --update; it can be corrected by hand too.
# pages: how each is opened, the words that are always on it, and those that were there only sometimes (a book's name).
# named: names for what has none in the app: where it is in what holds it ("at"), and, as needed, its size in dp and a word
# that is in there too ("inside"). Tests use such a name like any other label.
'''


class Atlas:
    def __init__(self, file):
        self.file, said = Path(file), None
        self.wrong = []
        if self.file.exists():
            try: said = yaml.safe_load(self.file.read_text(encoding='utf8'))
            except (yaml.YAMLError, UnicodeDecodeError) as e: self.wrong.append(f"{self.file}: {' '.join(str(e).split())}")
        said = said if isinstance(said, dict) else {}
        part = lambda key: {str(k): v for k, v in (said.get(key) or {}).items() if isinstance(v, dict)} if isinstance(said.get(key) or {}, dict) else {}
        self.pages, self.named = part('pages'), part('named')
        for name, it in self.named.items():
            if not it.get('at'): self.wrong.append(f'{self.file}: "{name}" needs "at", where it is in what holds it, such as "top right"')
            for key in it:
                if key not in ('at', 'size', 'inside'): self.wrong.append(f'{self.file}: "{name}": "{key}" means nothing here; there are at, size, inside')

    def words(self):
        return [x for page in self.pages.values() for x in [*(page.get('words') or []), *(page.get('sometimes') or [])]] + list(self.named)

    def learn(self, name, seen):
        """Takes over what is on a page now. seen: its words on each device, or in each state, that was looked at. What
        was there before and isn't on every one of them is only there sometimes."""
        page = self.pages.setdefault(name, {})
        always, sometimes = page.get('words'), list(page.get('sometimes') or [])
        for words in seen:
            if always is None: always = list(words); continue
            sometimes += [x for x in [*always, *words] if x not in always or x not in words]
            always = [x for x in always if x in words]
        # what was there only sometimes stays that: one look at a lucky moment doesn't say otherwise
        page['words'] = [x for x in always or [] if x not in sometimes]
        page['sometimes'] = list(dict.fromkeys(sometimes))

    def replace(self, name, seen):
        """The same, but forgetting the words that are nowhere any more."""
        page = self.pages[name]
        there = {x for words in seen for x in words}
        for key in ('words', 'sometimes'): page[key] = [x for x in page.get(key) or [] if x in there]
        self.learn(name, seen)

    def write(self):
        said = {'pages': self.pages, 'named': self.named}
        half = self.file.with_suffix('.part')
        half.write_text(ABOUT + yaml.safe_dump(said, allow_unicode=True, sort_keys=False, width=140), encoding='utf8')
        half.replace(self.file)

    def give_names(self, s, dp):
        for n in nameless(s):
            spot = spot_of(s, n, dp)
            for name, it in self.named.items():
                if it.get('at') == spot['at'] and (not it.get('size') or alike(it['size'], spot['size'])) and (
                        not it.get('inside') or any(re.search(rx(it['inside']), x) for x in spot['with'])):
                    n.label, n.named_here = name, True; break


def nameless(s):
    """What can be tapped and has no words. A switch inside a row that can be tapped as a whole has the row's."""
    for n in s.nodes:
        if not (n.on('clickable') or n.on('checkable')) or n.w <= 0 or n.h <= 0 or any(k.label for k in n.all()): continue
        if n.w > s.W * .9 and n.h > s.H * .6: continue    # the page itself
        row = n.parent
        if n.on('checkable') and row and row.on('clickable') and any(k.label for k in row.all()): continue
        yield n


def spot_of(s, n, dp):
    """Where it is: in the smallest thing around it that has words, or on the screen when that is most of it."""
    holder = n.parent
    while holder and not any(k.label for k in holder.all()): holder = holder.parent
    held = bool(holder) and holder.h < s.H * .6
    left, top, right, bottom = holder.box if held else (0, 0, s.W, s.H)
    third = lambda x, a, b, names: names[min(2, max(0, int(3 * (x - a) / max(1, b - a))))]
    at = f"{third(n.y, top, bottom, ('top', 'middle', 'bottom'))} {third(n.x, left, right, ('left', 'center', 'right'))}"
    return {'at': at if held else f'{at} of the screen', 'size': f'{n.w / dp:.0f} x {n.h / dp:.0f}',
            'with': [k.label for k in holder.all() if k.label] if held else []}


def alike(a, b):
    sizes = [[int(x) for x in re.findall(r'\d+', str(y))] for y in (a, b)]
    return len(sizes[0]) == 2 and all(abs(x - y) <= 2 for x, y in zip(*sizes))
