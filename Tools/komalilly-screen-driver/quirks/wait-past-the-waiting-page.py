# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A Motorola shows the app's own "Waiting for the server" while a cleared app starts (20 Dec), or still the page from
before: that is not its first page, which is waited for. (Before 22 Dec: in the core, app.py fresh_start.)"""


def first_page_shown(d, first):
    d.until(first, 30, 'the first page of a cleared app')
    return True
