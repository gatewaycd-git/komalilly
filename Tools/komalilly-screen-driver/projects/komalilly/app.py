# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What project.yaml can't say about Komalilly: signing in, libraries, the reader, the status button (the "bud"), and
the steps a test can use for them. The words are the app's own, in English."""
import re
import shutil
import time
from pathlib import Path

from driver import app
from driver.droid import Stuck
from driver.steps import STEPS, rx, step, web

COUNT = r'^\d+ / \d+$'
READ = r'^(Start|Continue|Read|Read again|Start reading|Read #.*)$'


def library_menu(s): return s.find('^Choose several libraries$') or s.find('^Show .* too$')


class App(app.App):
    def own_screens(self): return [*super().own_screens(), ('an open book', self.open_book, self.back)]

    def open_book(self, s):
        """A page being read: no words on it, or only the reader's controls or a page's error."""
        return s.pkg == self.pkg and not self.main(s) and (not s.labels() or s.find(COUNT))

    def send_form(self, host, user, password):
        """Fills in the sign-in form that is shown, and sends it."""
        insecure = self.reveal('^Allow insecure')[1]
        if not insecure: self.stop('no switch called Allow insecure connections')
        if not insecure.target().on('checked'): self.tap('^Allow insecure')
        self.fill('^Server address$', host)
        if not self.reveal('^http://$')[1]: self.tap('^https://$'); self.tap('^http://$', must=False)
        self.fill('^Username$', user); self.fill('^Password$', password, secret=True)
        for label, value in (('^Server address$', host), ('^Username$', user)):    # they may be scrolled off by now
            s, field = self.reveal(label, test=lambda s: s.field(label))
            if not field or field.text != value: self.stop('the form is not as typed', s)
        self.tap('^Sign in$', expect=None)

    def sign_in(self, host, user, password):
        # whichever part of the form the screen has room for
        here = lambda s: s.field('^(Password|Username|Server address)$')

        def form():
            self.send_form(host, user, password)
            self.until(lambda s: not here(s), 3, 'the form to go')    # what it said about the try before is no answer
            s = self.until(lambda s: not here(s) or s.find(r"Check|wrong|reach|refused|Incorrect|password (is|isn't)"), 30, 'an answer')
            if s is None or here(s): self.stop('the sign-in was not taken', s)
        return self.go(self.main, self.anywhere + [
            ('the sign-in form', here, form),
            ('the welcome page', '^Connect to a server$', lambda: self.tap('^Connect to a server$', expect='^Sign in to Komga$')),
            # in full: "Use another server or account" is on the start-up screen
            ('choosing a look', '^Use “.+”$', lambda: self.tap('^Use “.+”$')),
        ])

    # --- folders
    def add_library(self, *path):
        self.home(); self.tap('^Settings$', i=-1)
        self.tap('^Accounts & libraries$'); self.tap('^Add$', expect='^Local library$')
        self.tap('^Local library$', expect=None); self.until(lambda s: 'documentsui' in s.pkg, 15, 'the picker')
        self.pick_folder(*path)
        # the sheet comes once the folder has been looked through; nothing is touched before
        if not self.until('^Name this library$', 60, 'the sheet'): self.stop('the sheet to add the library did not come')
        any_field = lambda s: next((n for n in s.nodes if n.cls == 'EditText'), None)
        self.tap('^Name it yourself$', expect=any_field)
        self.fill('.', path[-1])
        self.tap('^Add and scan$', expect=lambda s: not s.find('^Add and scan$'), secs=60)

    # --- libraries and series
    def library(self, name):
        self.home_page()
        self.tap('^Choose library$', expect=library_menu)
        self.tap('^' + re.escape(name) + '$', expect=lambda s: not s.find('^Show .* too$')); return self.still()

    def home_page(self):
        self.home()
        self.tap('^Home$', i=-1, expect='^Choose library$')

    def browse(self):
        self.home(); self.tap('^Browse$', i=-1); return self.still()

    def series(self, name):
        for k in range(3):
            self.browse(); s, n = self.reveal('^' + re.escape(name) + '$')
            if n: return self.tap('^' + re.escape(name) + '$', expect=lambda s: s.find(READ) or s.find('^(Books|Download series|Download)$')) and self.still()
            time.sleep(4)    # a scan may not have finished
        return None

    def read(self, title):
        self.tap('^' + re.escape(title), expect=READ)
        self.read_on()

    def read_on(self):
        """Opens the book whose page is shown."""
        self.tap(READ, expect=lambda s: not self.main(s) and not s.find(READ), secs=20)
        self.go(lambda s: not s.find('^(Got it|GOT IT)$'), self.anywhere)

    # --- the reader
    def page(self):
        """'3 / 8', from the reader's controls (opened for it, and closed again)."""
        for secs in (0, 12, 12):    # a message at the bottom lies over the count for up to 10 s
            s = self.until(COUNT, secs, 'the page count')
            if s: break
            self.middle()
        else: self.stop(f'the reader shows no page count; this is {self.where()}')
        now = s.find(COUNT).label
        self.middle()
        self.until(lambda s: not s.find(COUNT), 3, 'the controls closed')
        return now

    def middle(self):
        """Opens or closes the controls; not on a button, which a page that didn't load has there."""
        s = self.look()
        buttons = [n for n in s.nodes if n.on('clickable') and n.h < s.H * .2]
        free = lambda y: not any(n.box[0] <= s.W // 2 <= n.box[2] and n.box[1] - 10 <= y <= n.box[3] + 10 for n in buttons)
        places = [int(s.H * part) for part in (.5, .45, .55, .4, .6, .35, .65)]
        self.xy(s.W // 2, next((y for y in places if free(y)), places[0]))

    def turn(self, n=1):
        """n pages on, or back when n is below 0."""
        s = self.look()
        for _ in range(abs(n)): self.xy(int(s.W * (.95 if n > 0 else .05)), s.H // 2, .5)

    def turn_to(self, page):
        """To a page by its number, from wherever the book opened. Either way can be on (a series read right to left),
        and in Continuous mode a tap goes on by a screen, which can be more or less than a page: what a tap does is
        measured with the first, and the rest is done in parts, so as not to run on into the next book. When it goes
        past, the nearest it comes to is near enough, two pages at most."""
        now, book = self.count()
        # first: what is tried until one shows what a tap does
        a_tap, best, first = None, 99, [1, 2, -1, -2, 3, -3] if page > now else [-1, -2, 1, 2, -3, 3]
        for _ in range(20):
            if now == page: return
            on = page > now
            # under half of the way: pages that can't be loaded are short, and a tap passes more of them. With the book's
            # file gone there is no way back from the next book
            taps = min(12, max(1, int(abs(page - now) / abs(a_tap) * .4))) if a_tap else first[0]
            if a_tap and (a_tap < 0) == on: taps = -taps
            self.turn(taps)
            after, shown = self.count()
            print(f'    · {taps} taps: page {now} -> {after} of {shown}', flush=True)
            left = shown != book    # it went on into the book before or after
            back = -1 if taps > 0 else 1
            for step in [back] * 4 + [-back] * 12:    # by one until it is this one again
                if shown == book: break
                self.turn(step)
                after, shown = self.count()
            off = abs(after - page)
            if off <= 2 and off == best: return    # as near as this screen lets it come
            best = min(best, off)
            if left: a_tap, first = None, [back, -back, 2 * back, -2 * back]    # says nothing of what a tap does
            elif after != now: a_tap = (after - now) / taps
            elif not a_tap: first = first[1:] or [1, -1, 2, -2, 3, -3]    # less than a page, or the book's end
            elif abs(taps) > 1:    # the measure was wrong (pages that still took their size): the other way first
                a_tap, first = None, [back, 2 * back, 3 * back, -back, -2 * back, -3 * back]
            now = after
        self.stop(f'page {page} was not reached, but {now}')

    def count(self): return [int(n) for n in self.page().split(' / ')]

    def leave_reader(self):
        out = lambda s: self.main(s) or s.find(READ)

        def once():    # it can take a moment to close: a second Back would leave the book's page too
            self.back()
            self.until(out, 5, 'the page the book was opened from')
        self.go(out, self.anywhere + [('the reader', lambda s: s.pkg == self.pkg, once)])

    # --- the bud
    def bud(self):
        """The labels on the bud's card."""
        self.tap("^What.s happening", expect=None)
        self.until(lambda s: s.labels(), 5, 'the card')
        return self.still().labels()

# --- the steps


@step('sign in')
def sign_in(d, at, user, password):
    """Signs in to a Komga server; nothing to do when the app is past that already."""
    d.reach(at)
    d.sign_in(str(at), user, password)


@step('send sign-in form')
def send_form(d, at, user, password):
    """Fills in the form that is shown, whatever comes of it: for a wrong address or password, or one more server."""
    d.reach(at)
    d.send_form(str(at), user, password)


@step('browse')
def browse(d, _): d.browse()


@step('add local library')
def add_library(d, path):
    """Opens the library named after the folder at path (in the device's storage, or on the "memory card/"); adds it first if it isn't there."""
    path = path.split('/')
    name = '^' + re.escape(path[-1]) + '$'
    d.home_page()
    d.tap('^Choose library$', expect=library_menu)
    if d.reveal(name)[1]: d.tap(name, expect=lambda s: not library_menu(s))
    else:
        d.back()
        d.add_library(*path)
        d.library(path[-1])


@step('downloads folder', needs=lambda line: None if line['downloads folder'] == 'app storage' else 'test server')
def downloads_folder(d, path):
    """Where downloads are kept: a folder in the device's storage, or on the "memory card/", or "app storage"."""
    d.home(); d.tap('^Settings$', i=-1)
    # some of the page: it may open scrolled down, and on a wide screen it comes beside the list
    d.tap('^Downloads & offline$', expect='^(Prefer downloaded files when online|Download over Wi-Fi only|Change location|Keep a copy of the Komga library list)$')
    if path == 'app storage':
        there = "^This app's own storage"
        if d.reveal('^Change location$')[1] and not d.still().find(there):
            d.tap('^Use app storage$', expect=there, secs=60)    # the downloads move first
        return
    if d.reveal(re.escape(re.sub('^memory card/', 'SD card or USB drive/', path).replace('/', ' › ')) + '$')[1]: return
    d.tap('^Change location$', expect=None); d.until(lambda s: 'documentsui' in s.pkg, 15, 'the picker')
    d.pick_folder(*path.split('/'))


@step('settings page')
def settings_page(d, name):
    """One of the pages in Settings. On a wide screen it comes beside the list, where its name stays on screen."""
    d.home(); d.tap('^Settings$', i=-1)
    d.tap(rx(name), expect=None)
    d.until(lambda s: False, 1, '')


@step('remove local library')
def remove_library(d, name):
    """From the app only, its files stay. Every one of that name; nothing when there is none."""
    mine, title = '^' + re.escape(name) + '$', f'^Remove {re.escape(name)}'
    settings_page(d, 'Accounts & libraries')
    for _ in range(5):
        if not d.reveal(mine)[1]: return
        STEPS['tap'](d, 'Remove', below=name, then=f'~Remove {name}')
        d.tap('^Remove$', i=-1, expect=lambda s: not s.find(title), secs=60)
    d.stop(f'{name} is still there')


@step('downloads page')
def downloads_page(d, _):
    """In Settings, under "Downloads & offline": what is being downloaded, waits, or came since the app was started."""
    settings_page(d, 'Downloads & offline')
    d.tap('^Downloads$', expect=lambda s: s.find('^(Downloading and waiting|Finished|No downloads yet this session.)$'))


@step('remove downloads', needs='test server')
def remove_downloads(d, _):
    """Of the series whose page is shown, from the device only; nothing when there are none."""
    menu, remove = '^Download(ed)?$', '^Delete downloaded series$'
    d.tap(menu, expect=lambda s: s.find(remove) or s.find('^Download series$'))
    if not d.still().find(remove): d.back(); return
    d.tap(remove, expect='^Confirm$')
    d.tap('^Confirm$', expect=lambda s: not s.find('^Confirm$'))
    if not d.until('^Download$', 30, 'the downloads gone'): d.stop('the downloads are still there')


@step('server book', needs='test server')
def server_book(d, file, server, user, password, library, folder):
    """Makes or replaces the one book of a series that belongs to this device alone, on the test server, and waits until
    the server has read it. folder: the library's, on this computer. Gives the series' name, to keep with "save as"."""
    ask = lambda path, **more: web(d, f'{server}/{path}', user=user, password=password, **more)
    series = f'Screen driver {Path(d.out).name}'    # no other name is ever written to
    if not Path(folder).is_dir(): d.stop(f'there is no folder {folder}: KOMGA_FOLDER')
    source, own = Path(d.test.file(file)), Path(folder, series)
    own.mkdir(exist_ok=True)
    target = own / source.name
    half = own / f'{source.name}.part'
    shutil.copyfile(source, half)    # not its time: the server goes by that
    half.replace(target)
    size = source.stat().st_size
    place = next((x['id'] for x in ask('libraries') if x['name'] == library), None)
    if not place: d.stop(f'the server has no library {library}')

    def book():
        there = ask('books/list?size=500', method='POST', send={'fullTextSearch': target.stem})['content']
        return next((b for b in there if b['seriesTitle'] == series and b['sizeBytes'] == size and b['media']['status'] == 'READY'), None)
    for _ in range(30):
        ask(f'libraries/{place}/scan', method='POST')
        d.pause(4)
        if book(): return series
    d.stop(f'the server did not take up {target}')


@step('forget progress', needs='test server')
def forget_progress(d, series, server, user, password):
    """Of every book in the series, on the server: as if nobody had read it."""
    ask = lambda path, **more: web(d, f'{server}/{path}', user=user, password=password, **more)
    for book in ask('books/list?size=500', method='POST', send={})['content']:
        if book['seriesTitle'] == series and book['readProgress']: ask(f"books/{book['id']}/read-progress", method='DELETE')


@step('open library')
def open_library(d, name): d.library(name)


@step('open series')
def open_series(d, name):
    if not d.series(name): d.stop(f'Browse has no series {name}')


@step('read')
def read(d, book): d.read(book)


@step('read again')
def read_again(d, _): d.read_on()


@step('turn pages')
def turn(d, n): d.turn(int(n))


@step('turn to page')
def turn_to(d, page): d.turn_to(int(page))


@step('page')
def page(d, _): return d.page()


@step('page is')
def page_is(d, expected, within=5):
    """The reader's count, "3 / 8"; "/ 8" for any page of eight."""
    end = time.time() + within
    while True:
        now = d.page()
        ok = now == expected or (str(expected).startswith('/') and now.endswith(f' {expected}'))
        if ok or time.time() > end: return ok, f'it is {now}, not {expected}'


@step('reading mode')
def reading_mode(d, mode):
    """Paged, Panels or Continuous, for the open book; the app keeps it for the next ones. It is in a panel beside the
    page on a tablet, and in a sheet behind a button on a phone."""
    chosen, panel = '^' + mode + '$', '^Reader type$'
    for _ in range(3):    # the first tap can go to the hint shown as a book opens
        d.middle()
        if d.until(lambda s: s.find('^Reading settings$') or s.find(panel), 4, ''): break
    if d.look().find('^Reading settings$'):
        d.tap('^Reading settings$', expect='^Reading mode$')
        d.tap('^Reading mode$', expect=panel)
    elif not d.still().find(chosen): d.tap(panel, expect=chosen)    # opens the list, where it isn't chosen already
    if not d.reveal(chosen)[1]: d.stop(f'there is no reading mode {mode}')
    d.tap(chosen, i=-1, expect=None)
    d.go(lambda s: not s.find(panel) and not s.find(COUNT), [
        ('the sheet', lambda s: s.find(panel) and s.find('^Reading mode$'), d.back),
        ('the list in the panel', lambda s: s.find(chosen) and s.find('^Panels$') and s.find('^Continuous$') and s.find('^Paged$'), lambda: d.tap(chosen, i=-1, expect=None)),
        ('the controls', lambda s: s.find(COUNT) or s.find(panel), d.middle)])


@step('reader controls')
def reader_controls(d, _):
    """Opens them, and leaves them open."""
    for _ in range(4):
        if d.until(COUNT, 3, 'the controls'): return
        d.middle()
    d.stop('the reader shows no controls')


@step('leave reader')
def leave_reader(d, _): d.leave_reader()


@step('open bud')
def open_bud(d, _):
    d.until(lambda s: not s.find('^Details$'), 20, '')    # its message is over
    return d.bud()


@step('bud says')
def bud_says(d, text, within=0):
    return bud(d, lambda card: any(re.search(rx(text), x) for x in card), within)


@step('bud does not say')
def bud_does_not_say(d, text, within=0):
    return bud(d, lambda card: not any(re.search(rx(text), x) for x in card), within)


def bud(d, test, within):
    """Opens the bud's card until what it says fits; the card is closed again. No is only believed the second time."""
    end = time.time() + within
    confirmed = False
    while True:
        card = open_bud(d, None)
        if not card: raise Stuck("the bud's card has no words")
        if test(card): d.back(); return True, ''
        if time.time() > end and confirmed: return False, f'it says {card}'    # left open, for the picture
        confirmed = time.time() > end
        d.back()
        d.pause(2)
