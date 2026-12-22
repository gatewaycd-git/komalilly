# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 10 keeps the home screen's upright after a start, when a test wants the device on its side: the turn, set
once more, is taken. (Before 21 Dec: in the core, droid.py start.)"""
import time


def turned_wrong_after_start(d):
    wanted = d.sh('settings get system user_rotation').strip()
    d.sh(f"settings put system user_rotation {'1' if wanted == '0' else '0'}")
    time.sleep(.5)
    d.sh(f'settings put system user_rotation {wanted}')
    return True
