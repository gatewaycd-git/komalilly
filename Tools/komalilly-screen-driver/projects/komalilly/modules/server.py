# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A test server: books of the device's own on it, and what was read of them. It touches nothing on the device."""
import shutil
from pathlib import Path

from driver.kit import step, web


@step('server book', needs='test server')
def server_book(d, file, server, user, password, library, folder):
    """Makes or replaces the one book of a series that belongs to this device alone, on the test server, and waits until
    the server has read it. folder: the library's, on this computer. Gives the series' name, to keep with "save as"."""
    ask = lambda path, **more: web(d, f'{server}/{path}', user=user, password=password, **more)
    series = f'Screen driver {Path(d.out).name}'    # no other name is ever written to
    if not Path(folder).is_dir(): d.stop(f'there is no folder {folder}: KOMGA_FOLDER')
    source, own = Path(d.test.file(file)), Path(folder, series)
    own.mkdir(exist_ok=True)
    target = own / source.name
    half = own / f'{source.name}.part'
    shutil.copyfile(source, half)    # not its time: the server goes by that
    half.replace(target)
    size = source.stat().st_size
    place = next((x['id'] for x in ask('libraries') if x['name'] == library), None)
    if not place: d.stop(f'the server has no library {library}')

    def book():
        there = ask('books/list?size=500', method='POST', send={'fullTextSearch': target.stem})['content']
        return next((b for b in there if b['seriesTitle'] == series and b['sizeBytes'] == size and b['media']['status'] == 'READY'), None)
    for _ in range(30):
        ask(f'libraries/{place}/scan', method='POST')
        d.pause(4)
        if book(): return series
    d.stop(f'the server did not take up {target}')


@step('forget progress', needs='test server')
def forget_progress(d, series, server, user, password):
    """Of every book in the series, on the server: as if nobody had read it."""
    ask = lambda path, **more: web(d, f'{server}/{path}', user=user, password=password, **more)
    for book in ask('books/list?size=500', method='POST', send={})['content']:
        if book['seriesTitle'] == series and book['readProgress']: ask(f"books/{book['id']}/read-progress", method='DELETE')
