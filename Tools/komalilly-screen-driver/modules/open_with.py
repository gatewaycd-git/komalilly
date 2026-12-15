# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Files opened from another app: Android's own Files app shows a file, and the app under test is chosen to open it."""
import re
import subprocess
import sys
from pathlib import Path

from driver.kit import Stuck, step

NEEDS = {'a helper app may be installed': 'a small app of the driver\'s own (sender/) is put on it for a test, and taken off again'}
SENDER = 'app.screendriver.sender'
SENT = '/data/local/tmp/screen-driver-sent'
WAYS = ('whole', 'stream', 'slow', 'unnamed', 'gone', 'refused')

FILES = re.compile(r'documentsui$')
CHOOSERS = ('android', 'com.android.intentresolver', 'com.google.android.intentresolver')
STORAGE = 'content://com.android.externalstorage.documents'
ONCE = '^(Just once|JUST ONCE)$'


def files(s): return bool(FILES.search(s.pkg))


def show_folder(d, folder):
    """The Files app at a folder of the device's own storage."""
    its_name = d.sh('pm list packages documentsui').split()[0].replace('package:', '')    # there may be other apps for files
    d.sh(f'am force-stop {its_name}')    # it stays where it was last
    if int(d.sh('getprop ro.build.version.sdk')) >= 29:
        place = f'{STORAGE}/document/primary%3A{folder.replace("/", "%2F").replace(" ", "%20")}'
        d.sh(f"am start -p {its_name} -a android.intent.action.VIEW -t vnd.android.document/directory -d '{place}'")
        if not d.until(files, 20, 'the Files app'): d.stop('the Files app did not open')
        return
    # older ones crash when they are asked for a folder
    d.sh(f'am start -p {its_name} -a android.provider.action.BROWSE -d {STORAGE}/root/primary')
    if not d.until(files, 20, 'the Files app'): d.stop('the Files app did not open')
    for part in folder.split('/'): d.tap('^' + re.escape(part) + '$')


def chosen(d, app):
    """What to do when Android asks with which app: this one, and only this time."""
    def choose():
        # the app chosen last stands on top, ready to be tapped: that can be another one
        if not d.look().find(f'^Open with {app}'):
            d.tap(f'^{app}')
            d.until(lambda s: s.pkg == d.pkg or s.find(ONCE), 5, 'the question how often')
        if d.look().find(ONCE): d.tap(ONCE)
    return 'which app', lambda s: s.pkg in CHOOSERS and s.find(f'({app}|{ONCE})'), choose


SELECTED = r'^\d+ selected$'


def open_file(d, name):
    """Opens a file shown in the Files app. On Android 10 a tap on the middle of its card or row selects it instead
    ("1 selected"); its name itself opens it. Where that selected it all the same, another part of the name is tried,
    then the list view."""
    label = '^' + re.escape(name) + '$'
    for attempt in range(4):
        if attempt == 3 and d.look().find('^List view$'): d.tap('^List view$', expect=None); d.pause(1)
        s, n = d.reveal(label)
        if not n: d.stop(f'the Files app shows no file {name}', s)
        d.touch(n.box[0] + int(n.w * (.5 if attempt % 2 == 0 else .8)), n.y)
        came = d.until(lambda s: not files(s) or s.find(SELECTED), 20, 'the file opened')
        if came and not files(came): return
        if came and came.find(SELECTED): d.back(); d.until(lambda s: not s.find(SELECTED), 5, 'the selection gone')
    d.stop(f'a tap on {name} in the Files app selects it, but does not open it')


@step('open with app')
def open_with_app(d, file, named='Komalilly'):
    """Taps a file in Android's Files app (its path in the device's storage) and opens it with the app under test, which
    is called this (named) where Android asks which app it is to be."""
    folder, _, name = str(file).rpartition('/')
    show_folder(d, folder)
    open_file(d, name)
    d.go(lambda s: s.pkg == d.pkg, [chosen(d, named), ('not there yet', files, lambda: d.pause(1))])


@step('files app is shown')
def files_shown(d, _, within=8):
    """The app under test closed by itself."""
    return bool(d.until(files, within, 'the Files app')), f'this is {d.where()}'


@step('send to app', needs='a helper app may be installed')
def send_to_app(d, file, way='stream', type='application/octet-stream', named=None):
    """Another app asks the app under test to open a file of the project. way: whole (it can be read anywhere), stream
    (only from beginning to end), slow (that, after 6 seconds), unnamed (a stream that says no name), gone (it is not
    there any more) or refused. The other app says "This is the app that sent it" when it is back in front."""
    if way not in WAYS: raise Stuck(f'a file is sent {", ".join(WAYS)}; not {way}')
    if SENDER not in d.sh(f'pm list packages {SENDER}'):
        made = subprocess.run([sys.executable, Path(__file__).parent.parent / 'sender' / 'make.py'], capture_output=True, text=True)
        if made.returncode: raise Stuck(f'the helper app was not made: {made.stderr.strip()[-300:]}')
        said = d.adb('install', '-r', made.stdout.strip().splitlines()[-1], timeout=120)
        if 'Success' not in said: raise Stuck(f'the helper app was not installed: {said.strip()[-200:]}')
    def clean_up():
        d.sh(f'rm -f {SENT}')
        d.adb('uninstall', SENDER)
    d.at_end['sender'] = clean_up
    source = Path(d.test.file(file))
    d.adb('push', str(source), SENT, timeout=600)
    d.sh(f'chmod 644 {SENT}')
    name = str(named or source.name).replace("'", '')
    d.sh(f"am start -f 0x10008000 -n {SENDER}/.Send --es app {d.pkg} --es way {way} --es name '{name}' --es type '{type}'")
    if not d.until(lambda s: s.pkg == d.pkg, 20, 'the app under test'): d.stop('the app under test did not open the file')


@step('back in files')
def back_in_files(d, _):
    """Back, until the Files app is there again: the app under test must not be shown in between."""
    d.back()
    if not d.until(files, 8, 'the Files app'): return False, f'one Back led to {d.where()}'
    return True, ''
