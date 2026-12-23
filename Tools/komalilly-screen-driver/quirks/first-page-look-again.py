# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A look taken while the app starts can still hold what came before (Android 12, 20 Dec): once the screen is still,
the first page of a cleared app is waited for again. (Before 21 Dec: in the core, app.py fresh_start.)"""


def first_page_shown(d, first):
    if not first(d.still()): d.until(first, 30, 'the first page of a cleared app')
    return True
