# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A test server: books of the device's own on it, and what was read of them. It touches nothing on the device.
Before a run that has a test that needs one, it is asked whether it is there: a run without it would only find out test by
test, each after its own wait."""
import os
import re
import shutil
import socket
import urllib.error
from pathlib import Path

from driver.kit import Stuck, step, web

ABOUT = {'kit': 1, 'uses': [], 'hooks': ['before_run']}


def before_run(run):
    """The test servers this run's tests need answer, and know their account; otherwise nothing is run, and that says why."""
    if 'test server' not in run.needs: return
    servers = [('the test server', os.environ.get('KOMGA_HOST') or '127.0.0.1:25600', 'KOMGA_USER', 'KOMGA_PASSWORD')]
    files = [Path(run.project, 'tests', f'{name}.yaml') for tests in run.tests.values() for name in tests]
    if os.environ.get('KOMGA_2_HOST') and any(read(f).count('KOMGA_2_') for f in files):
        servers.append(('the second test server', os.environ['KOMGA_2_HOST'], 'KOMGA_2_USER', 'KOMGA_2_PASSWORD'))
    for what, host, user, password in servers:
        url = f"http://{re.sub(r'^https?://', '', host).rstrip('/')}/api/v1/libraries"
        try: web(None, url, user=os.environ.get(user), password=os.environ.get(password))
        except urllib.error.HTTPError as e:
            if e.code in (401, 403): raise Stuck(f'{what} at {host} does not take the account in {user} and {password}: correct them') from None
            raise Stuck(f'{what} at {host} answers, but with an error ({e.code}): look at it') from None
        except (OSError, ValueError) as e:    # refused, no answer, no such address, not Komga
            said, then = in_words(e)
            raise Stuck(f'{what} at {host} {said}: {then}'.replace('{setting}', 'KOMGA_2_HOST' if '2_' in user else 'KOMGA_HOST')) from None


def in_words(error):
    """What went wrong, and what to do about it."""
    why, start = getattr(error, 'reason', error), 'start it (for the Docker ones: Docker Desktop, then its container)'
    if isinstance(why, ConnectionRefusedError): return 'does not answer: nothing listens there', start
    if isinstance(why, TimeoutError): return 'gave no answer in 30 s', 'look at it: it may be starting, or stuck'
    if isinstance(why, socket.gaierror): return 'is not an address this computer can find', 'correct {setting}'
    if isinstance(error, ValueError): return 'answers, but not as Komga does', 'correct {setting}'
    return f'does not answer ({type(why).__name__})', start


def read(file):
    try: return file.read_text(encoding='utf8', errors='replace')
    except OSError: return ''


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


@step('forget read list', needs='test server')
def forget_read_list(d, name, server, user, password):
    """Deletes the read lists of this name on the server, if there are any."""
    ask = lambda path, **more: web(d, f'{server}/{path}', user=user, password=password, **more)
    for found in ask('readlists?unpaged=true')['content']:
        if found['name'] == name: ask(f"readlists/{found['id']}", method='DELETE')
