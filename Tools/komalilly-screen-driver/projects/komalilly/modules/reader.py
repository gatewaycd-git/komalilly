# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""An open book: opening it, turning pages, how it is read, and leaving it."""
import io
import re
import time

from PIL import Image, ImageChops

from driver.kit import step
from driver.steps import switch, switch_of


def read_on(d):
    """Opens the book whose page is shown."""
    d.tap(d.READ, expect=lambda s: not d.main(s) and not s.find(d.READ), secs=20)
    d.go(lambda s: not s.find('^(Got it|GOT IT)$'), d.anywhere)


def page_now(d):
    """'3 / 8', from the reader's controls (opened for it, and closed again)."""
    for secs in (0, 12, 12):    # a message at the bottom lies over the count for up to 10 s
        s = d.until(d.COUNT, secs, 'the page count')
        if s: break
        middle(d)
    else: d.stop(f'the reader shows no page count; this is {d.where()}')
    now = s.find(d.COUNT).label
    middle(d)
    d.until(lambda s: not s.find(d.COUNT), 3, 'the controls closed')
    return now


def middle(d):
    """Opens or closes the controls; not on a button, which a page that didn't load has there."""
    s = d.look()
    buttons = [n for n in s.nodes if n.on('clickable') and n.h < s.H * .2]
    free = lambda y: not any(n.box[0] <= s.W // 2 <= n.box[2] and n.box[1] - 10 <= y <= n.box[3] + 10 for n in buttons)
    places = [int(s.H * part) for part in (.5, .45, .55, .4, .6, .35, .65)]
    d.xy(s.W // 2, next((y for y in places if free(y)), places[0]))


def go_on(d, n=1):
    """n pages on, or back when n is below 0."""
    s = d.look()
    # not nearer to the edge: held sideways, Android's three buttons can be along it, over the page (Android 12, 23 Dec)
    for _ in range(abs(n)): d.xy(int(s.W * (.88 if n > 0 else .12)), s.H // 2, .5)


def go_to(d, page):
    """To a page by its number, from wherever the book opened. Either way can be on (a series read right to left),
    and in Continuous mode a tap goes on by a screen, which can be more or less than a page: what a tap does is
    measured with the first, and the rest is done in parts, so as not to run on into the next book. When it goes
    past, the nearest it comes to is near enough, two pages at most."""
    label = page_now(d)
    now, book = count(label)
    # first: what is tried until one shows what a tap does
    a_tap, best, first = None, 99, [1, 2, -1, -2, 3, -3] if page > now else [-1, -2, 1, 2, -3, 3]
    for _ in range(20):
        if now == page: return
        on = page > now
        # under half of the way: pages that can't be loaded are short, and a tap passes more of them. With the book's
        # file gone there is no way back from the next book
        taps = min(12, max(1, int(abs(page - now) / abs(a_tap) * .4))) if a_tap else first[0]
        if a_tap and (a_tap < 0) == on: taps = -taps
        go_on(d, taps)
        before, label = label, page_now(d)
        after, shown = count(label)
        print(f'    · {taps} taps: page {now} -> {after} of {shown}', flush=True)
        left = shown != book    # it went on into the book before or after
        back = -1 if taps > 0 else 1
        for step in [back] * 4 + [-back] * 12:    # by one until it is this one again
            if shown == book: break
            go_on(d, step)
            label = page_now(d)
            after, shown = count(label)
        off = abs(after - page)
        # as near as this screen lets it come: it went past, or nowhere. From pages 2-3 back to 2 alone is on the way to 1
        if off <= 2 and off == best and (label == before or (after > page) != (now > page)): return
        best = min(best, off)
        if left: a_tap, first = None, [back, -back, 2 * back, -2 * back]    # says nothing of what a tap does
        elif after != now: a_tap = (after - now) / taps
        elif not a_tap: first = first[1:] or [1, -1, 2, -2, 3, -3]    # less than a page, or the book's end
        elif abs(taps) > 1:    # the measure was wrong (pages that still took their size): the other way first
            a_tap, first = None, [back, 2 * back, 3 * back, -back, -2 * back, -3 * back]
        now = after
    d.stop(f'page {page} was not reached, but {now}')


def count(label):
    """The page in "2-3 / 8", the first of two side by side, and how many there are."""
    now, book = label.split(' / ')
    return min(int(n) for n in now.split('-')), int(book)


def leave(d):
    out = lambda s: d.main(s) or s.find(d.READ)

    def once():    # it can take a moment to close: a second Back would leave the book's page too
        d.back()
        d.until(out, 5, 'the page the book was opened from')
    d.go(out, d.anywhere + [('the reader', lambda s: s.pkg == d.pkg, once)])


@step('read')
def read(d, book):
    d.tap('^' + re.escape(str(book)), expect=d.READ)    # str: a name such as 04 comes from YAML as a number
    read_on(d)


@step('read again')
def read_again(d, _): read_on(d)


@step('read without recording')
def read_incognito(d, _):
    """Opens the book whose page is shown, so that the place in it stays what it was."""
    d.tap('^More ways to read$', expect='^Read incognito$')
    d.tap('^Read incognito$', expect=lambda s: not d.main(s) and not s.find(d.READ), secs=20)
    d.go(lambda s: not s.find('^(Got it|GOT IT)$'), d.anywhere)


@step('turn pages')
def turn(d, n): go_on(d, int(n))


@step('turn to page')
def turn_to(d, page): go_to(d, int(page))


@step('turn until')
def turn_until(d, label, way='on', times=12):
    """On, or back, until label is shown: in Continuous mode a tap goes by a screen, however many pages that is."""
    if way not in ('on', 'back'): d.stop(f'the pages are turned on or back, not {way}')
    if d.still().find(label): return
    for _ in range(times):
        go_on(d, 1 if way == 'on' else -1)
        # it glides there for a second or more, and a page has no words to tell by whether it still moves
        if d.until(label, 3, ''): return
    d.stop(f'{label} is not come to in {times} turns')


@step('swipe the page')
def swipe_the_page(d, way, dp=None, ms=250, askew=0.0):
    """The finger goes left, right or up over the middle of the page: dp far (120, up two fifths of the screen), in ms.
    askew: how far it goes up as well, for each step sideways, or sideways for each step up."""
    s = d.look()
    far = dp * d.dp() if dp else s.H * .4 if way == 'up' else 120 * d.dp()
    x, y = {'left': (-far, -far * askew), 'right': (far, -far * askew), 'up': (-far * askew, -far)}.get(way) or d.stop(f'not a way to swipe: {way}')
    d.guard(s)
    d.sh(f'input swipe {int((s.W - x) / 2)} {int((s.H - y) / 2)} {int((s.W + x) / 2)} {int((s.H + y) / 2)} {int(ms)}')
    time.sleep(.6)    # it slides to its place


@step('page')
def page(d, _): return page_now(d)


@step('page is')
def page_is(d, expected, within=5):
    """The reader's count, "3 / 8"; "/ 8" for any page of eight."""
    end = time.time() + within
    while True:
        now = page_now(d)
        ok = now == expected or (str(expected).startswith('/') and now.endswith(f' {expected}'))
        if ok or time.time() > end: return ok, f'it is {now}, not {expected}'


@step('reading mode')
def reading_mode(d, mode):
    """Paged, Panels or Continuous, for the open book; the app keeps it for the next ones. It is in a panel beside the
    page on a tablet, and in a sheet behind a button on a phone."""
    chosen, panel, panels = '^' + mode + '$', '^Reader type$', re.compile('^Panels mode$')
    for _ in range(3):    # the first tap can go to the hint shown as a book opens
        middle(d)
        if d.until(lambda s: s.find('^Reading settings$') or s.find(panel), 4, ''): break
    if d.look().find('^Reading settings$'):
        d.tap('^Reading settings$', expect='^Reading mode$')
        d.tap('^Reading mode$', expect=panel)
    is_on = (its := switch_of(d.still(), panels)) and its.on('checked')
    if mode == 'Panels': switch(d, 'Panels mode', True)
    elif mode == 'Paged' and is_on: switch(d, 'Panels mode', False)    # it goes back to Paged
    else:
        if not d.still().find(chosen): d.tap(panel, expect=chosen)    # opens the list, where it isn't chosen already
        if not d.reveal(chosen)[1]: d.stop(f'there is no reading mode {mode}')
        d.tap(chosen, i=-1, expect=None)
    d.go(lambda s: not s.find(panel) and not s.find(d.COUNT), [
        ('the sheet', lambda s: s.find(panel) and s.find('^Reading mode$'), d.back),
        ('the list in the panel', lambda s: s.find(chosen) and s.find('^Continuous$') and s.find('^Paged$'), lambda: d.tap(chosen, i=-1, expect=None)),
        ('the controls', lambda s: s.find(d.COUNT) or s.find(panel), lambda: middle(d))])


@step('page layout')
def page_layout(d, layout):
    """Single page, Double pages or Double pages (no cover), for paged reading; the app keeps it for the next books."""
    chosen, panel = '^' + re.escape(layout) + '$', '^Page layout$'
    for _ in range(3):    # the first tap can go to the hint shown as a book opens
        if d.until(lambda s: s.find('^Reading settings$') or s.find(panel), 4, ''): break
        middle(d)
    if d.look().find('^Reading settings$'):
        d.tap('^Reading settings$', expect='^Reading mode$')
        d.tap('^Reading mode$', expect='^Reader type$')
    if not d.reveal(chosen)[1]: d.tap(panel, expect=chosen)    # a list on wide screens, buttons in the phone's sheet
    d.tap(chosen, i=-1, expect=None)
    d.go(lambda s: not s.find(panel) and not s.find(d.COUNT), [
        ('the sheet', lambda s: s.find(panel) and s.find('^Reading mode$'), d.back),
        ('the list in the panel', lambda s: s.find('^Single page$') and s.find('^Double pages$'), lambda: d.tap(chosen, i=-1, expect=None)),
        ('the controls', lambda s: s.find(d.COUNT) or s.find(panel), lambda: middle(d))])


def words_at(page):
    """Where the white words are on a page of the test comics: left, top and bottom, in parts of its height."""
    bright = ImageChops.darker(ImageChops.darker(*page.split()[:2]), page.split()[2]).point(lambda v: 255 * (v > 200))
    # not at the edges: Android's bars can lie over the page there
    w, h = page.size
    box = bright.crop((0, int(h * .08), w, int(h * .9))).getbbox()
    return box and [round(n / h, 3) for n in (box[0], box[1], box[3])]


def drawn_alike(png):
    """Whether two pages side by side have their words in the same places, as the test comics do, and what they are."""
    screen = Image.open(io.BytesIO(png)).convert('RGB')
    small = screen.resize((screen.width // 8, screen.height // 8), Image.NEAREST)
    paper = max((c for c in small.getcolors(small.width * small.height) if max(c[1]) > 40 and min(c[1]) < 200), default=None)
    if not paper: return False, 'no page of the test comics is there'
    same = ImageChops.difference(screen, Image.new('RGB', screen.size, paper[1])).convert('L').point(lambda v: 255 * (v < 12))
    left, top, right, bottom = same.getbbox()
    half = (right - left) // 2
    one, other = (words_at(screen.crop((x, top, x + half, bottom))) for x in (left, left + half))
    ok = bool(one and other) and all(abs(a - b) <= .02 for a, b in zip(one, other))
    return ok, f'the words (left, top, bottom) are at {one} on the left page and at {other} on the right one'


@step('two pages are')
def two_pages_are(d, how, within=5):
    """alike: both drawn at the same size (23 Dec: one was twice too big and cut off, and its number was right)."""
    if how != 'alike': d.stop(f'two pages are: alike, not {how}')
    end = time.time() + within
    while True:
        ok, words = drawn_alike(d.picture())
        if ok or time.time() > end: return ok, words
        time.sleep(.5)


@step('reader controls')
def reader_controls(d, _):
    """Opens them, and leaves them open."""
    for _ in range(4):
        if d.until(d.COUNT, 3, 'the controls'): return
        middle(d)
    d.stop('the reader shows no controls')


@step('reader controls are')
def reader_controls_are(d, state):
    """open or closed. A page has no words of its own to see or not to see: the app in front, and the count, tell."""
    if state not in ('open', 'closed'): d.stop(f'the controls are open or closed, not {state}')
    if state == 'open': return bool(d.until(d.COUNT, 5, 'the controls')), f'they are closed; this is {d.where()}'
    end = time.time() + 2    # they take a moment to come up
    while time.time() < end:
        s = d.look()
        if s.pkg != d.pkg: d.stop(f'the app is not in front, {s.pkg} is')
        if s.find(d.COUNT): return False, 'they are open'
        time.sleep(.3)
    return True, ''


@step('leave reader')
def leave_reader(d, _): leave(d)


@step('text controls')
def text_controls(d, _):
    """Shows the bar of the reader for EPUB books, in either of the two."""
    if text_bar(d): return
    if not d.main(d.still()):
        # Android 17 once told nothing of a bar that was open, however often it was tapped (25 Dec)
        print('    Android tells of no bar after 4 taps: the book is closed and opened again')
        leave(d)
        read_on(d)
        if text_bar(d): return
    d.stop('the reader does not show its bar')


def text_bar(d):
    bar = '^(Table of contents|Open Table of Contents)$'
    for attempt in range(4):
        s = d.still()
        if s.find(bar): return True
        strip = s.find('^Show the controls$')    # one reader has a strip for it along the top
        # the bar can be there and Android not know of it yet: a tap in the middle closes it, and the next one opens it
        # again, which is told anew. Never the strip twice: the bar's buttons are over it then
        d.touch(*((strip.x, strip.y) if strip and not attempt else (s.W // 2, s.H // 2)))
        if d.until(bar, 5, 'the bar of the reader'): return True
    return False


@step('larger text')
def larger_text(d, _):
    """In the settings of Komga's reader for EPUB, opened before: one step up, and down again. The size a run that was
    cut off left is kept by the app, so it isn't always 100%."""
    def size():
        s = d.still()
        button = s.find('^Larger text$') or d.stop('the text size is not shown')
        # there is the line height below it, and how far one has read at the page's foot
        beside = [n for n in s.nodes if re.match(r'^\d+%$', n.label) and abs(n.y - button.y) < button.h / 2]
        return int(beside[0].label[:-1]) if beside else d.stop(f'no text size beside its buttons: {s.labels()[:40]}')

    was = size()
    d.tap('^Larger text$', expect=None)
    time.sleep(1)
    now = size()
    d.shot('komga-larger')
    d.tap('^Smaller text$', expect=None)
    return now > was, f'it is {now}% after {was}%'


@step('view mode')
def view_mode(d, mode):
    """Continuous or Paginated, in the ッツ reader with a book open; the app keeps it for the next ones."""
    settings = '^View Mode$'
    text_controls(d, None)
    d.tap('^Settings$', expect=settings)
    d.tap(f'^{mode}$', expect=None)
    d.tap('^Return$', expect=lambda s: not s.find(settings))
