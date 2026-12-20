# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The app's own saved data (its databases) on the device, changed as root, for the damaged-data test (19 Dec). Before
a test damages a file, "keep saved data" copies them all aside; "put back saved data" puts them back as they were, so
the test copy is as it was (signed in) for the tests after it."""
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
    # "1<>": opened to write without being cut short (Android 8's dd has no conv=notrunc)
    as_root(d, f'for x in {database} {database}-wal; do if [ -f $x ]; then printf {words} 1<>$x || exit 1; fi; done')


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
