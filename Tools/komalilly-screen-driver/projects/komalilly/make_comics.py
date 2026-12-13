# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Makes the comics the tests use, in the folder comics: two series of three books, each page with its own words, and a
shorter, red one to replace a book with; a large one, whose download can be interrupted; and an EPUB in two versions. Needs Pillow."""
import io
import random
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent / 'comics'


def book(path, words, pages, colour, noise=0):
    """noise: so many bytes are added to each page, after the picture, where nothing reads them."""
    path.parent.mkdir(parents=True, exist_ok=True)
    font = ImageFont.load_default(size=110)
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n in range(1, pages + 1):
            page = Image.new('RGB', (800, 1200), colour)
            ImageDraw.Draw(page).text((60, 300), f'{words}\n\npage {n}\nof {pages}', font=font, fill='white')
            data = io.BytesIO()
            page.save(data, 'JPEG', quality=80)
            comic.writestr(f'{n:03}.jpg', data.getvalue() + random.Random(n).randbytes(noise))


def formats(path):
    """A page of every kind of picture that Pillow can write, each in a colour of its own."""
    path.parent.mkdir(parents=True, exist_ok=True)
    kinds = ('jpg', 'JPEG', (170, 30, 30)), ('png', 'PNG', (20, 90, 60)), ('gif', 'GIF', (30, 60, 130)), ('webp', 'WEBP', (120, 30, 130)), ('bmp', 'BMP', (150, 90, 20)), ('avif', 'AVIF', (20, 120, 130))
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n, (ending, kind, colour) in enumerate(kinds, 1):
            data = io.BytesIO()
            Image.new('RGB', (800, 1200), colour).save(data, kind)
            comic.writestr(f'{n:03}.{ending}', data.getvalue())


def epub(path, title, words):
    """Three chapters, with the words in every paragraph: a book opens where it was left, which can be anywhere."""
    path.parent.mkdir(parents=True, exist_ok=True)
    xml = '<?xml version="1.0" encoding="utf-8"?>'
    chapters = range(1, 4)
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as file:
        file.writestr('mimetype', 'application/epub+zip', zipfile.ZIP_STORED)
        file.writestr('META-INF/container.xml', f'{xml}<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                      '<rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        file.writestr('book.opf', f'{xml}<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">'
                      f'<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>{title}</dc:title><dc:language>en</dc:language>'
                      '<dc:identifier id="id">urn:uuid:7d1c2a4e-0000-4000-8000-000000000401</dc:identifier>'
                      '<meta property="dcterms:modified">2026-12-12T00:00:00Z</meta></metadata><manifest>'
                      '<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>'
                      + ''.join(f'<item id="c{n}" href="c{n}.xhtml" media-type="application/xhtml+xml"/>' for n in chapters)
                      + '</manifest><spine>' + ''.join(f'<itemref idref="c{n}"/>' for n in chapters) + '</spine></package>')
        file.writestr('nav.xhtml', f'{xml}<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">'
                      '<head><title>Contents</title></head><body><nav epub:type="toc"><ol>'
                      + ''.join(f'<li><a href="c{n}.xhtml">Chapter {n}</a></li>' for n in chapters) + '</ol></nav></body></html>')
        for n in chapters:
            file.writestr(f'c{n}.xhtml', f'{xml}<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter {n}</title></head><body>'
                          f'<h1>{words}, chapter {n}</h1>' + f'<p>{words}: the old gate creaked in the evening wind.</p>' * 40 + '</body></html>')


for series, colour in (('Alpha', (20, 90, 60)), ('Beta', (30, 60, 130))):
    for n in (1, 2, 3):
        pages = 16 if (series, n) == ('Beta', 1) else 8    # long enough to have pages that aren't loaded ahead
        book(HERE / 'Changed Files' / series / f'{series} 0{n}.cbz', f'{series} 0{n}\nOLD', pages, colour)
book(HERE / 'new' / 'Alpha 01.cbz', 'Alpha 01\nNEW', 3, (170, 30, 30))
# 3 MB: at 60 KB a second there is time to do something while it comes. The same each time, so as not to be another file
book(HERE / 'large' / 'Large 01.cbz', 'Large 01', 4, (90, 60, 20), noise=750_000)
formats(HERE / 'formats' / 'Formats' / 'Formats 01.cbz')
epub(HERE / 'epub' / 'Gate' / 'Gate 01.epub', 'Gate 01', 'The first version')
epub(HERE / 'new' / 'Gate 01.epub', 'Gate 01', 'The second version')
print(f'made in {HERE}')
