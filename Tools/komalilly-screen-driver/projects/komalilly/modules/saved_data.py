# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The app's own saved data (its databases) on the device, changed as root, for the damaged-data test (19 Dec). Before
a test damages a file, "keep saved data" copies them all aside; "put back saved data" puts them back as they were, so
the test copy is as it was (signed in) for the tests after it. And the folders it may read, taken away (item 7, 19 Dec):
as when the app is restored onto a new phone, its libraries kept but not the system's leave to read their folders."""
from driver.kit import step

NEEDS = {'root': "its app's own files may be changed as root (su): emulators, never anybody's phone"}
FILES = {'app': 'komelia', 'offline': 'offline'}


def files(d): return f'/data/data/{d.pkg}/files'


def kept(d): return f'/data/data/{d.pkg}/kept-by-the-screen-driver'


def as_root(d, command):
    """Runs it as root; when it fails the test stops, as what comes after it would prove nothing."""
    done = d.sh(f"su 0 sh -c '{command}'; echo \"=$?\"").strip()
    said, _, code = done.rpartition('=')
    if code.strip() != '0': d.stop(f'as root ({code.strip()}): {said.strip()[:200] or command[:200]}')
    return said.strip()


def end(d):
    d.meant_to_run = False
    d.sh(f'am force-stop {d.pkg}')


@step('keep saved data', needs='root')
def keep_saved_data(d, _=True):
    """The app ended, its databases (with their logs) copied aside, in its own folder."""
    end(d)
    as_root(d, f'rm -rf {kept(d)} && mkdir {kept(d)} && cp -a {files(d)}/*.sqlite* {kept(d)}/')


@step('damage saved data', needs='root')
def damage_saved_data(d, which):
    """[which]: app (settings) or offline (servers, downloads, progress). The app is ended; the start of the file and of
    its write-ahead log are written over, so that SQLite takes it for no database at all."""
    end(d)
    database = f'{files(d)}/{FILES[which]}.sqlite'
    words = 'DAMAGED-BY-THE-SCREEN-DRIVER-' * 4
    # quirks/write-over-without-dd.py (Android 8)
    write = d.quirk('write_over', words, '$x') or f'printf {words} | dd of=$x conv=notrunc 2>/dev/null'
    as_root(d, f'for x in {database} {database}-wal; do if [ -f $x ]; then {write} || exit 1; fi; done')


@step('put back saved data', needs='root')
def put_back_saved_data(d, _=True):
    """The app ended; its databases as "keep saved data" found them, and what the repair left (the damaged copies, the
    notes of damage) gone. Nothing when nothing was kept."""
    end(d)
    if 'yes' not in as_root(d, f'[ -d {kept(d)} ] && echo yes || true'): return
    owner = as_root(d, f'stat -c %u:%g {files(d)}')
    as_root(d, f'rm -rf {files(d)}/*.sqlite* {files(d)}/*-damaged {files(d)}/damaged && '
               f'cp -a {kept(d)}/. {files(d)}/ && chown -R {owner} {files(d)} && restorecon -RF {files(d)} && '
               f'rm -rf {kept(d)}')


def put_back(d, folder, pieces):
    """Installs an app from its pieces in a folder on the device, all in one go; says what Android said."""
    said = d.sh('pm install-create -r')
    session = said.partition('[')[2].partition(']')[0]
    if not session.isdigit(): return said
    for piece in pieces:
        wrote = d.sh(f'pm install-write {session} {piece} {folder}/{piece}')
        if 'Success' not in wrote:
            d.sh(f'pm install-abandon {session}')
            return wrote
    return d.sh(f'pm install-commit {session}')


@step('take folder access away')
def take_folder_access_away(d, _=True):
    """Every folder the app was given leave to read (local libraries, the downloads folder) is no longer, as after a
    restore onto a new phone: the app is taken off with its data kept ("uninstall -k"), which ends its folder grants,
    and the same app put back at once. The folders and their files stay as they are; so do the app's own data.
    (19 Dec: this stopped and started Android's framework before, which hung the phone emulator and made the tablet's
    crash: never again.)"""
    end(d)
    kept_in = '/data/local/tmp/folder-access'
    found = [x.strip()[len('package:'):] for x in d.sh(f'pm path {d.pkg}').splitlines() if x.startswith('package:')]
    if not found: d.stop(f'{d.pkg} is not installed here')
    # every piece: an app from Google Play has several, and none of them goes back without the others
    copied = d.sh(f'rm -rf {kept_in}; mkdir -p {kept_in} && cp {" ".join(found)} {kept_in}/ && ls {kept_in}').split()
    if len(copied) != len(found): d.stop(f'only {len(copied)} of the app\'s {len(found)} pieces could be kept: left as it is')
    try:
        said = d.sh(f'cmd package uninstall -k {d.pkg} || pm uninstall -k {d.pkg}')
        if 'Success' not in said: d.stop(f'the app could not be taken off with its data kept: {said.strip()}')
        said = put_back(d, kept_in, copied)
    finally:
        # never leave the device without the app, whatever happened above
        if not d.sh(f'pm path {d.pkg}').strip(): said = put_back(d, kept_in, copied)
        there = d.sh(f'pm path {d.pkg}').count('package:')
        if there == len(copied): d.sh(f'rm -rf {kept_in}')
    if there != len(copied): d.stop(f'the app could not be put back (its {len(copied)} pieces are in {kept_in}): {said.strip()}')
    # each grant: "targetPkg=<app>" with "persisted=0x3" on the line after it; none may be left for this app
    grants = d.sh(f'dumpsys activity permissions | grep -A1 "targetPkg={d.pkg}$" | grep -c "persisted=0x[1-3]" || true')
    if grants.strip() not in ('', '0'): d.stop(f'the app still has {grants.strip()} folder grants')
