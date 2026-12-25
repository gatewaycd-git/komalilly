# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 9 and older: their Files app crashes when it is asked to show a folder directly, so it is opened at the
top of the device's own storage and walked to the folder, one name at a time. (Before 21 Dec this was a check on
the Android version inside modules/open_with.py, show_folder.)"""
import re

STORAGE = 'content://com.android.externalstorage.documents'
FILES = re.compile(r'documentsui$')


def show_folder(d, its_name, folder):
    d.sh(f'am start -p {its_name} -a android.provider.action.BROWSE -d {STORAGE}/root/primary')
    if not d.until(lambda s: bool(FILES.search(s.pkg)), 20, 'the Files app'): d.stop('the Files app did not open')
    # its list comes in a moment after its window: a name was looked for in the empty one (25 Dec, Android 8)
    d.until('^(Android|Alarms|DCIM|Download)$', 20, 'the list of folders')
    for part in folder.split('/'): d.tap('^' + re.escape(part) + '$')
    return True
