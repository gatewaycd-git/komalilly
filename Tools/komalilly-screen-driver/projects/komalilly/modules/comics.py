# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Comics that are made for a test as it runs, and put on the device."""
import secrets
import sys
import zipfile
from pathlib import Path

from driver.kit import step

PROJECT = Path(__file__).resolve().parent.parent


@step('protected comic')
def protected_comic(d, file, to):
    """Puts the comic at file (a CBZ) on the device as a CBR with a password, and gives that password, to keep with
    "save as". It is another one each time: the app remembers those it was given, and wouldn't ask again."""
    sys.path.insert(0, str(PROJECT))    # make_rar is beside make_comics, which uses it too
    try: from make_rar import rar5
    finally: sys.path.remove(str(PROJECT))
    password = secrets.token_hex(4)
    with zipfile.ZipFile(d.test.file(file)) as plain: pages = [(name, plain.read(name)) for name in plain.namelist()]
    made = Path(d.out, 'protected.cbr')
    made.write_bytes(rar5(pages, password=password))
    try: said = d.adb('push', str(made), to, timeout=600)
    finally: made.unlink()
    if 'error' in said: d.stop(f'{to} was not copied: {said.strip()}')
    return password
