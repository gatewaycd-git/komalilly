# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Libraries, the series in them, and the device's own libraries."""
import re
import time

from driver.kit import do, step


def menu(s): return s.find('^Choose several libraries$') or s.find('^Show .* too$')


def show(d, name):
    d.home_page()
    d.tap('^Choose library$', expect=menu)
    d.tap('^' + re.escape(name) + '$', expect=lambda s: not s.find('^Show .* too$')); return d.still()


def opened(d, s):
    """A series' page is shown. Browse has a "Books" too, so it must not be that one."""
    return not s.find('^Choose library$') and (s.find(d.READ) or s.find('^(Books|Download series|Download)$'))


def find_series(d, name):
    for k in range(3):
        d.browse(); s, n = d.reveal('^' + re.escape(name) + '$')
        # tried again: a tap can come to nothing while the list takes in what is new on the server (the Moto on 20 Dec,
        # Android 12 on 22 Dec, both just after it was given a book). The log says where such a tap went
        if n and d.tap('^' + re.escape(name) + '$', expect=lambda s: opened(d, s), must=k == 2): return d.still()
        if n: continue
        time.sleep(4)    # a scan may not have finished
    return None


def add(d, *path):
    d.home(); d.tap('^Settings$', i=-1)
    d.tap('^Accounts & libraries$'); d.tap('^Add$', expect='^Local library$')
    d.tap('^Local library$', expect=None); d.until(lambda s: 'documentsui' in s.pkg, 15, 'the picker')
    d.pick_folder(*path)
    # the sheet comes once the folder has been looked through; nothing is touched before
    # its title or its button: a small screen shows only one of them, depending on how far it is scrolled
    if not d.until('^(Name this library|Add and scan)$', 60, 'the sheet'): d.stop('the sheet to add the library did not come')
    any_field = lambda s: next((n for n in s.nodes if n.cls == 'EditText'), None)
    # a folder added before brings its name back ("Added in Komalilly before"), in a field that is there already; the
    # sheet may show "Name it yourself" for a moment until it has read that
    if not any_field(d.still()): d.tap('^Name it yourself$', expect=any_field, must=False)
    s = d.until(any_field, 10, 'the field for the name')
    if not s: d.stop('there is no field to name the library in')
    # the folder's own name is in it already; typing needs the keyboard, and on Android 8 held sideways the way to put it
    # away closed the sheet (24 Dec)
    if any_field(s).text != path[-1]: d.fill('.', path[-1])
    d.tap('^Add and scan$', expect=lambda s: not s.find('^Add and scan$'), secs=60)


@step('browse')
def browse(d, _): d.browse()


@step('open library')
def open_library(d, name): show(d, name)


@step('open series')
def open_series(d, name):
    if not find_series(d, name): d.stop(f'Browse has no series {name}')


@step('add local library')
def add_library(d, path):
    """Opens the library named after the folder at path (in the device's storage, or on the "memory card/"); adds it first if it isn't there."""
    path = path.split('/')
    name = '^' + re.escape(path[-1]) + '$'
    d.home_page()
    d.tap('^Choose library$', expect=menu)
    if d.reveal(name)[1]: d.tap(name, expect=lambda s: not menu(s))
    else:
        d.back()
        add(d, *path)
        show(d, path[-1])


@step('remove local library')
def remove_library(d, name):
    """From the app only, its files stay. Every one of that name, with the others of its folder of libraries; nothing
    when there is none."""
    mine, title = '^' + re.escape(name) + '$', '^Remove .'
    do(d, 'settings page', 'Accounts & libraries')
    for _ in range(5):
        if not d.reveal(mine)[1]:
            time.sleep(4)    # a slow device lists them a while after the page is there
            if not d.reveal(mine)[1]: return
        do(d, 'tap', 'Remove', below=name, then='/^Remove ./')
        d.tap('^Remove$', i=-1, expect=lambda s: not s.find(title), secs=60)
    d.stop(f'{name} is still there')



@step('tap if there')
def tap_if_there(d, label):
    """Taps it when it is on the screen, and goes on either way: for what is only there sometimes (an old run's
    "Start over")."""
    if d.look().find('^' + re.escape(label) + '$'): d.tap('^' + re.escape(label) + '$')


@step('as unread')
def as_unread(d, _):
    """On a book's page: marks it unread when it is read, so a test can begin from an unread book. A device whose app is
    never cleared keeps what earlier tests read to its end (20 Dec, the TCL)."""
    d.tap('^More$', expect='^Mark as (read|unread)$')
    if d.look().find('^Mark as unread$'): d.tap('^Mark as unread$', expect=lambda s: not s.find('^Mark as unread$'))
    else: d.back()
