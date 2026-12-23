# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android's own screen reader (uiautomator dump, used when the fast one fails) can crash while a screen is changing
(Android 12): it is tried 20 times, every other time compressed. (Before 21 Dec: in the core, droid.py read_screen.)"""


def screen_dump_tries(d): return 20
