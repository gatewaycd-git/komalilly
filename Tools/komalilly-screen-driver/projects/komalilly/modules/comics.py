# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Comics that are made for a test as it runs, and put on the device."""
import importlib
import secrets
import sys
import zipfile
from pathlib import Path

from driver.kit import step

PROJECT = Path(__file__).resolve().parent.parent


@step('protected comic')
def protected_comic(d, file, to, password=None, old=False):
    """Puts the comic at file (a CBZ) on the device with a password, as a CBR, a CB7 or a CBZ, and gives that password, to keep
    with "save as". It is another one each time: the app remembers those it was given, and wouldn't ask again. With
    password it gets that one; old: a CBZ gets it in the old way."""
    password = str(password or secrets.token_hex(4))
    with zipfile.ZipFile(d.test.file(file)) as plain: pages = [(name, plain.read(name)) for name in plain.namelist()]
    if to.endswith('.cbr'): data = maker('make_rar').rar5(pages, password=password)
    elif to.endswith('.cb7'): data = maker('make_7z').seven_zip(pages, password)
    else: data = (maker('make_zip').zip_old if old else maker('make_zip').zip_aes)(pages, password)
    return put(d, data, to, password)


@step('protected pdf')
def protected_pdf(d, to):
    """Puts a PDF of three pages on the device, with a password that is another one each time, and gives that."""
    password = secrets.token_hex(4)
    pages = [(612, 792, 0, (150, 90, 20), f'protected, page {n}') for n in (1, 2, 3)]
    return put(d, maker('make_pdf').pdf(pages, password), to, password)


def maker(name):
    """One of those beside make_comics, which uses them too."""
    sys.path.insert(0, str(PROJECT))
    try: return importlib.import_module(name)
    finally: sys.path.remove(str(PROJECT))


def put(d, data, to, password):
    made = Path(d.out, 'protected-book')
    made.write_bytes(data)
    try: said = d.adb('push', str(made), to, timeout=600)
    finally: made.unlink()
    if 'error' in said: d.stop(f'{to} was not copied: {said.strip()}')
    return password
