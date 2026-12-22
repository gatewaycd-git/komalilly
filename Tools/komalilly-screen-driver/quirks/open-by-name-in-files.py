# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 10's Files app: a tap on the middle of a file's card or row selects it ("1 selected") instead of opening it.
Its name itself opens it; where that selected it all the same, another part of the name is tried, then the list view.
(Before 22 Dec: in modules/open_with.py, open_file.)"""
import re

FILES = re.compile(r'documentsui$')
SELECTED = r'^\d+ selected$'


def file_tapped(d, name):
    """After the first tap on the file: True once it is open."""
    label = '^' + re.escape(name) + '$'
    left = lambda s: not FILES.search(s.pkg)
    for attempt in range(4):
        if attempt:
            if attempt == 3 and d.look().find('^List view$'): d.tap('^List view$', expect=None); d.pause(1)
            s, n = d.reveal(label)
            if not n: d.stop(f'the Files app shows no file {name}', s)
            d.touch(n.box[0] + int(n.w * (.5 if attempt % 2 == 0 else .8)), n.y)
        came = d.until(lambda s: left(s) or s.find(SELECTED), 20, 'the file opened')
        if came and left(came): return True
        if came: d.back(); d.until(lambda s: not s.find(SELECTED), 5, 'the selection gone')
    d.stop(f'a tap on {name} in the Files app selects it, but does not open it')
