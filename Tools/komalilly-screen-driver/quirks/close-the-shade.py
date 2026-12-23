# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A just-started Android 12 can leave the notification shade pulled down over everything when its lock screen goes,
and nothing of the app is seen then (17 Dec, three minutes lost). "collapse" is said even when nothing is open; a
device without the command says so, and that is all. (Before 21 Dec: in the core, droid.py wake.)"""


def woken(d):
    d.sh('cmd statusbar collapse')
