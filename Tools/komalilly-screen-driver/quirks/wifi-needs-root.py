# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 8 doesn't let adb turn Wi-Fi on or off ("Killed"); an emulator's root may. (Before 22 Dec: in
modules/around.py, wifi.)"""


def wifi_refused(d, switch):
    d.sh(f'su 0 {switch}')
    return True
