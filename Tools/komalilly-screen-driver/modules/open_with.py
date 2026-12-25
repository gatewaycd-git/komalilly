# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Files opened from another app: Android's own Files app shows a file, and the app under test is chosen to open it."""
import re
import subprocess
import sys
from contextlib import contextmanager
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
    # Android 9 and older crash when they are asked for a folder: quirks/browse-folder-from-the-top.py (21 Dec)
    if d.quirk('show_folder', its_name, folder): return
    place = f'{STORAGE}/document/primary%3A{folder.replace("/", "%2F").replace(" ", "%20")}'
    d.sh(f"am start -p {its_name} -a android.intent.action.VIEW -t vnd.android.document/directory -d '{place}'")
    if not d.until(files, 20, 'the Files app'): d.stop('the Files app did not open')


def copies(d):
    """The other builds of the app under test that are on the device: app.name.beta beside app.name, and the like."""
    base = '.'.join(d.pkg.split('.')[:2])
    there = [line.replace('package:', '').strip() for line in d.sh(f'pm list packages {base}').splitlines()]
    return sorted(p for p in there if p != d.pkg and (p == base or p.startswith(base + '.')))


@contextmanager
def only_this_copy(d):
    """25 Dec: Android's question shows the copies of an app by the same name, and the first one was taken, whichever it
    was. On an emulator the others are switched off meanwhile (what is in them stays). A real device is left as it is:
    chosen() stops there before it opens a file in a copy that may be somebody's own."""
    off = copies(d) if d.serial.startswith('emulator-') else []
    try:
        for p in off: d.sh(f'pm disable-user --user 0 {p}')
        yield
    finally:
        for p in off: d.sh(f'pm enable {p}')


def rows(s, app):
    """The apps of this name that Android offers: the one chosen last is named in the title, the others in a list."""
    return [n for n in s.nodes if n.label and re.search(f'^(Open with )?{app}$', n.label) and n.w > 0 and n.h > 0]


def chosen(d, app):
    """What to do when Android asks with which app: this one, and only this time."""
    def choose():
        if len(rows(d.look(), app)) > 1:
            d.stop(f'Android offers several apps called {app}, and does not say which is which: beside {d.pkg} there is '
                   f'{", ".join(copies(d)) or "another one"}. Take it off this device, or run this test on an emulator')
        # the app chosen last stands on top, ready to be tapped: that can be another one
        if not d.look().find(f'^Open with {app}'):
            d.tap(f'^{app}')
            d.until(lambda s: s.pkg == d.pkg or s.find(ONCE), 5, 'the question how often')
        if d.look().find(ONCE): d.tap(ONCE)
    return 'which app', lambda s: s.pkg in CHOOSERS and s.find(f'({app}|{ONCE})'), choose


def open_file(d, name):
    """Opens a file shown in the Files app."""
    s, n = d.reveal('^' + re.escape(name) + '$')
    if not n: d.stop(f'the Files app shows no file {name}', s)
    d.touch(n.x, n.y)
    if d.quirk('file_tapped', name): return    # quirks/open-by-name-in-files.py (Android 10)
    if not d.until(lambda s: not files(s), 20, 'the file opened'): d.stop(f'a tap on {name} in the Files app does not open it')


@step('open with app')
def open_with_app(d, file, named='Komalilly'):
    """Taps a file in Android's Files app (its path in the device's storage) and opens it with the app under test, which
    is called this (named) where Android asks which app it is to be."""
    folder, _, name = str(file).rpartition('/')
    with only_this_copy(d):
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
