# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --map writes down what is on a page; run.py --sanity says what is different now, and which tests that is for.
The words the tests look for are compared without a device, see labels.py. Which page to open next, and what had better not be
tapped, is for who uses this: nothing is opened that isn't in the map or asked for."""
import contextlib
import difflib
import io
import re
import time
import traceback
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from PIL import Image, ImageDraw

from . import labels, private, project
from .atlas import nameless, spot_of
from .droid import Halted, Stuck
from .valid import File

SCREENS = 25    # of one page, at most


def mistakes(its):
    """What is wrong with the map, as lines that say where."""
    yield from its.map.wrong
    given = File(its.map.file, set(its.settings), (), its)
    for name, page in its.map.pages.items():
        if not page.get('to'): yield f'{its.map.file}: page "{name}" needs "to", the steps that open it'
        yield from given.lines(page.get('to'), f'page "{name}", step')


# --- on a device


def look_over(d, name, out):
    """(the words on the whole page, those that can be tapped, what can be tapped and has no name)."""
    words, can_tap, spots, only_here = [], [], {}, set()
    boxes = sorted((b for b in d.still().nodes if b.on('scrollable') and b.h > d.look().H * .25), key=lambda b: -b.w * b.h)[:1]
    box = boxes[0].box if boxes else None
    to_top(d, box)
    for number in range(1, SCREENS + 1):
        s = d.still()
        if s.pkg != d.pkg: raise Stuck(f'the app is not in front, {s.pkg} is')
        words += [x for x in s.labels() if x not in words]
        only_here |= {n.label for n in s.nodes if getattr(n, 'named_here', False)}
        can_tap += [n.label for n in s.nodes if n.label and n.label not in can_tap and n.target().on('clickable')]
        new = []
        for n in nameless(s):
            if any(k.label for k in n.all()): continue
            if box and (n.box[1] <= box[1] or n.box[3] >= box[3] or n.box[0] <= box[0] or n.box[2] >= box[2]) and inside(n, box): continue    # cut off by the edge
            spot = spot_of(s, n, d.dp())
            key = (spot['at'], spot['size'])
            if key not in spots: new.append(n); spots[key] = {**spot, 'screens': 0}
            spots[key]['screens'] += 1
        if new or number == 1: draw(d, new, out / f"{re.sub(r'[^a-z0-9]+', '-', name.lower()).strip('-')}-{number}.png")
        if not box: break
        before = s.key(); d.guard(s); d.swipe_in(box, True)
        if d.still(3).key() == before: break
    to_top(d, box)
    # half behind something else a thing has another size on each screen: what is there twice alike is sure, or at the start
    return words, can_tap, only_here, [x for x in spots.values() if x['screens'] > 1 or number == 1]


def inside(n, box): return n.x >= box[0] and n.x <= box[2] and n.y >= box[1] - 4 and n.y <= box[3] + 4


def to_top(d, box):
    for _ in range(SCREENS if box else 0):
        before = d.still().key(); d.swipe_in(box, False)
        if d.still(3).key() == before: return


def draw(d, those, path):
    """The picture of the screen, with a box around what has no name."""
    shown = Image.open(io.BytesIO(d.picture())).convert('RGB')
    pen = ImageDraw.Draw(shown)
    for n in those: pen.rectangle(n.box, outline='#d21f1f', width=max(4, shown.width // 200))
    shown.save(path)


def on_device(where, pages, app_id, serial, name, out):
    """Opens the pages, {name: steps}, on one device, in a process of its own: {page: {words, can tap, nameless} or {why}}.
    What it does is in log.txt, beside the pictures."""
    folder = Path(out, 'sanity', name)
    folder.mkdir(parents=True, exist_ok=True)
    found = {}
    private.know_serial(serial)
    with private.Log(folder / 'log.txt') as log, contextlib.redirect_stdout(log), contextlib.redirect_stderr(log):
        try: look_at(project.Project(where), pages, app_id, serial, folder, found)
        except (Exception, SystemExit) as e:
            traceback.print_exc()
            for page in pages: found.setdefault(page, {'why': private.hide(f'{type(e).__name__}: {e}')})
    return found


def look_at(its, pages, app_id, serial, folder, found):
    from driver.lists import Job    # here, not above: these read this module themselves
    from parts.tests import Test
    its.map.pages.update({name: {**its.map.pages.get(name, {}), 'to': to} for name, to in pages.items()})
    d = its.app(serial, app_id, str(folder), None, its)
    test = Test(Job(str(its.file)), d, {})
    try:
        d.begin()
        for name, to in pages.items():
            print(f'\n## {name}')
            try:
                test.run(to)
                words, can_tap, only_here, spots = look_over(d, name, folder)
                found[name] = {'words': words, 'can tap': can_tap, 'only here': sorted(only_here), 'nameless': spots}
            except Halted: raise
            except Exception as e:
                traceback.print_exc()
                found[name] = {'why': str(e) if isinstance(e, Stuck) else f'{type(e).__name__}: {e}'}
            crashes = d.crashes()
            if crashes:
                found[name] = {'why': f'the app crashed: {crashes[0]}'}
                why = d.opens_again()
                if why: raise Stuck(why)
                d.begin()
    finally: d.end()


def look(its, pages, devices, out, app_id):
    """{page: {device: what is there}}, all devices side by side."""
    with ProcessPoolExecutor(len(devices)) as side_by_side:
        at = {name: side_by_side.submit(on_device, str(its.folder), pages, app_id, serial, name, out) for name, serial in devices.items()}
        done = {name: x.result() for name, x in at.items()}
    return {page: {name: done[name][page] for name in devices} for page in pages}


# --- --map


def add_page(its, name, to, devices, out, app_id):
    found = look(its, {name: to}, devices, out, app_id)[name]
    for device, x in found.items():
        if 'why' in x: print(f"{device}: it can't be opened: {x['why']}")
    good = {device: x for device, x in found.items() if 'why' not in x}
    if not good: print('nothing was written down'); return 1
    its.map.learn(name, [x['words'] for x in good.values()])
    its.map.write()
    page = its.map.pages[name]
    print(f'"{name}" is in {its.map.file}: {len(page["words"])} words that are always there, {len(page["sometimes"])} that come and go')
    can_tap = list(dict.fromkeys(x for it in good.values() for x in it['can tap']))
    print('\ncan be tapped there:\n  ' + '\n  '.join(can_tap or ['nothing that has a name']))
    print_nameless({f'{name}': good}, its)
    print(f'\npictures: {Path(out, "sanity")}\nnext, what one of them opens: run.py --map "ITS NAME" --to "open page: {name}" "tap: WHAT TO TAP"')
    return 1 if len(good) < len(found) else 0


def print_nameless(pages, its):
    """What has no name yet, once for all pages: {page: {device: what is there}}. Gives how many."""
    spots = {}
    for page, devices in pages.items():
        for device, x in devices.items():
            for spot in x.get('nameless', []):
                it = spots.setdefault((spot['at'], spot['size']), {**spot, 'where': []})
                if (place := f'{page} ({device})') not in it['where']: it['where'].append(place)
    only_here = sorted({n for devices in pages.values() for x in devices.values() for n in x.get('only here', [])})
    if only_here: print(f'\nhas its name only from the map; in the app, and so for a screen reader, it has none: {", ".join(only_here)}')
    if not spots: return 0
    print(f'\ncan be tapped and has no name (a red box in the pictures). For one that a test needs, under "named" in {its.map.file.name}:')
    for it in spots.values():
        of = f' of what says "{it["with"][0][:40]}"' if it['with'] else ''
        print(f'  a name: {{at: {it["at"]}, size: {it["size"]}}}    # {it["at"]}{of}; {", ".join(it["where"][:3])}' + (f' and {len(it["where"]) - 3} more' if len(it['where']) > 3 else ''))
    return len(spots)


# --- --sanity


def words_of_tests(its):
    """The lines about words that tests look for and the app doesn't have, and how many were compared."""
    looked_at, missing, wrong = labels.check(its)
    lines = list(wrong)
    for x in missing:
        line = f'"{x["label"]}"' + (', one of the words a pattern looks for,' if x['one of several'] else '') + ' is nowhere in the app'
        if x['like']: line += f'; it has "{x["like"][:80]}"'
        lines.append(line + '\n      ' + in_short([str(Path(w).relative_to(its.folder)) for w in x['where']]))
    return looked_at, lines


def in_short(those): return ', '.join(those[:4]) + (f' and {len(those) - 4} more' if len(those) > 4 else '')


def changes(its, name, devices):
    """What is different on a page from what the map says of it."""
    page = its.map.pages[name]
    always, sometimes = page.get('words') or [], page.get('sometimes') or []
    asked = {}
    for (label, is_code), where in labels.Asked(its).labels.items():
        if not is_code: asked.setdefault(label.lstrip('~'), []).extend(where)
    good = {device: x for device, x in devices.items() if 'why' not in x}
    for device, x in devices.items():
        if 'why' in x: yield f"{device}: it can't be opened: {x['why']}"
    there = list(dict.fromkeys(w for x in good.values() for w in x['words']))
    new = [w for w in there if w not in always and w not in sometimes]
    for word in always:
        without = [device for device, x in good.items() if word not in x['words']]
        if not without: continue
        close = difflib.get_close_matches(word, new, 1, .5)
        line = f'gone{"" if len(without) == len(devices) else " on " + ", ".join(without)}: "{word}"' + (f', maybe "{close[0]}" now' if close else '')
        if word in asked: line += '\n      tests look for it: ' + in_short([str(Path(w).relative_to(its.folder)) for w in asked[word]])
        yield line
    if new: yield 'new: ' + ', '.join(f'"{w[:60]}"' for w in new[:12]) + (f' and {len(new) - 12} more' if len(new) > 12 else '')


def run(its, devices, out, app_id, update=False):
    """Gives the exit code: 1, something was found."""
    began = time.time()
    looked_at, lines = words_of_tests(its)
    print(f'{looked_at} labels of the tests compared with the words of the app: {len(lines) or "nothing"} to look at', flush=True)
    for line in lines: print(f'  {line}')
    count = len(lines)
    if devices:
        pages = look(its, {name: page['to'] for name, page in its.map.pages.items()}, devices, out, app_id)
        for name, found in pages.items():
            different = list(changes(its, name, found))
            count += len(different)
            print(f'\n{name}: ' + ('as in the map' if not different else ''))
            for line in different: print(f'  {line}')
        print_nameless(pages, its)
        if update:
            for name, found in pages.items():
                if seen := [x['words'] for x in found.values() if 'why' not in x]: its.map.replace(name, seen)
            its.map.write()
            print(f'\n{its.map.file} takes all of this for right now. Was something of it wrong? Put the map back, and correct the app')
        elif count: print('\nwhen that is how the app is meant to be: --sanity --update')
        print(f'pictures: {Path(out, "sanity")}')
    elif its.map.pages: print('the pages of the map are opened with -d')
    print(f"DONE {'nothing found' if not count else f'{count} to look at'}, in {time.time() - began:.0f} s")
    return 1 if count else 0
