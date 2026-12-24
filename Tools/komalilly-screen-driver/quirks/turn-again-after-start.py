# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 10 keeps the home screen's upright after a start, when a test wants the device on its side: the turn, set
once more, is taken. (Before 21 Dec: in the core, droid.py start.)
Android 16 (a Motorola, 24 Dec) goes further: its navigation bar writes the home screen's upright into the setting
itself. So what is wanted is what the test turned it to, not what the setting says by now."""
import time


def turned_wrong_after_start(d):
    wanted = d.turned_to
    if wanted is None: wanted = int(d.sh('settings get system user_rotation').strip() == '1')
    d.sh(f'settings put system user_rotation {1 - wanted % 2}')
    time.sleep(.5)
    d.sh(f'settings put system user_rotation {wanted}')
    return True
