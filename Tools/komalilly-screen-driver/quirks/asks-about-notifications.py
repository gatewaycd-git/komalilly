# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 13 and newer ask whether an app may show notifications, over whatever is shown, the first time it wants to.
True when this app has not been answered yet. (Before 22 Dec: in the project's modules/downloading.py.)"""


def asks_about_notifications(d): return 'POST_NOTIFICATIONS: granted=false' in d.sh(f'dumpsys package {d.pkg}')
