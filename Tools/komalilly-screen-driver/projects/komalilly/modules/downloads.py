# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Where downloads are kept, the list of them, and removing them."""
import re

from driver.kit import do, step


@step('downloads folder', needs=lambda line: None if line['downloads folder'] == 'app storage' else 'test server')
def downloads_folder(d, path):
    """Where downloads are kept: a folder in the device's storage, or on the "memory card/", or "app storage"."""
    d.home(); d.tap('^Settings$', i=-1)
    # some of the page: it may open scrolled down, and on a wide screen it comes beside the list
    d.tap('^Downloads & offline$', expect='^(Prefer downloaded files when online|Download over Wi-Fi only|Change location|Keep a copy of the Komga library list)$')
    if path == 'app storage':
        there = "^This app's own storage"
        # 23 Dec, Android 8: the page had not scrolled to it, and the downloads stayed on a card that was gone, unsaid
        if not d.reveal('^Change location$')[1]:
            do(d, 'settings page', 'Downloads & offline')
            if not d.reveal('^Change location$')[1]: d.stop('where the downloads are kept is nowhere on the page')
        if not d.still().find(there): d.tap('^Use app storage$', expect=there, secs=60)    # the downloads move first
        return
    chosen = re.escape(re.sub('^memory card/', 'SD card or USB drive/', path).replace('/', ' › ')) + '$'
    if d.reveal(chosen)[1]: return
    refused = r"^(That folder (holds|is part of) your local library .*|Your local libraries couldn't be read .*)$"
    for attempt in range(2):
        d.tap('^Change location$', expect=None); d.until(lambda s: 'documentsui' in s.pkg, 15, 'the picker')
        d.pick_folder(*path.split('/'))
        if d.until(chosen, 30, 'the folder that was picked'): return
        why = d.reveal(refused)[1]    # under the buttons, out of sight on a small screen
        left = why and re.match(r'That folder holds your local library (.+?), so ', why.label)
        # a library in a folder of the tests themselves is what a test that was cut off left behind
        if attempt or not left or not path.startswith('Komalilly'): break
        do(d, 'remove local library', left[1])
        do(d, 'settings page', 'Downloads & offline')
    d.stop(f'the app did not take {path} for the downloads: ' + (why.label if why else 'it does not say why'))


@step('downloads page')
def downloads_page(d, _):
    """In Settings, under "Downloads & offline": what is being downloaded, waits, or came since the app was started."""
    do(d, 'settings page', 'Downloads & offline')
    d.tap('^Downloads$', expect=lambda s: s.find('^(Downloading and waiting|Finished|No downloads yet this session.)$'))


@step('remove downloads', needs='test server')
def remove_downloads(d, _):
    """Of the series whose page is shown, from the device only; nothing when there are none."""
    menu, remove = '^Download(ed)?$', '^Delete downloaded series$'
    d.tap(menu, expect=lambda s: s.find(remove) or s.find('^Download series$'))
    if not d.still().find(remove): d.back(); return
    d.tap(remove, expect='^Confirm$')
    d.tap('^Confirm$', expect=lambda s: not s.find('^Confirm$'))
    if not d.until('^Download$', 30, 'the downloads gone'): d.stop('the downloads are still there')
