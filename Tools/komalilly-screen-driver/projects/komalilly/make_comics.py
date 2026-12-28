# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Makes the comics the tests use, in the folder comics: two series of three books, each page with its own words, and a
shorter, red one to replace a book with; a large one, whose download can be interrupted; an EPUB in two versions; and a
series each of RAR, 7z and TAR, ZIP and PDF files of every kind. Needs Pillow."""
import io
import random
import struct
import tarfile
import zipfile
import zlib
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from make_7z import seven_zip
from make_pdf import pdf, scanned_pdf
from make_rar import rar4, rar5
from make_zip import zip_of

HERE = Path(__file__).resolve().parent / 'comics'


def book(path, words, pages, colour, noise=0):
    """noise: so many bytes are added to each page, after the picture, where nothing reads them."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for name, data in pictures(words, pages, colour, noise): comic.writestr(name, data)


def pictures(words, pages, colour, noise=0):
    font = ImageFont.load_default(size=110)
    for n in range(1, pages + 1):
        page = Image.new('RGB', (800, 1200), colour)
        ImageDraw.Draw(page).text((60, 300), f'{words}\n\npage {n}\nof {pages}', font=font, fill='white')
        data = io.BytesIO()
        page.save(data, 'JPEG', quality=80)
        yield f'{n:03}.jpg', data.getvalue() + random.Random(n).randbytes(noise)


def formats(path):
    """A page of every kind of picture that Pillow can write, each in a colour of its own."""
    path.parent.mkdir(parents=True, exist_ok=True)
    kinds = ('jpg', 'JPEG', (170, 30, 30)), ('png', 'PNG', (20, 90, 60)), ('gif', 'GIF', (30, 60, 130)), ('webp', 'WEBP', (120, 30, 130)), ('avif', 'AVIF', (20, 120, 130)), ('bmp', 'BMP', (150, 90, 20))
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n, (ending, kind, colour) in enumerate(kinds, 1):
            data = io.BytesIO()
            Image.new('RGB', (800, 1200), colour).save(data, kind)
            comic.writestr(f'{n:03}.{ending}', data.getvalue())


def png16(colour, size=(800, 1200)):
    """A PNG with 16 bits for each colour, as scanners make them; one number for a grey one. Pillow can't write those."""
    def part(kind, data): return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    row = b'\0' + b''.join(struct.pack('>H', c * 257) for c in colour) * size[0]
    head = struct.pack('>IIBBBBB', *size, 16, 0 if len(colour) == 1 else 2, 0, 0, 0)
    return b'\x89PNG\r\n\x1a\n' + part(b'IHDR', head) + part(b'IDAT', zlib.compress(row * size[1])) + part(b'IEND', b'')


def prints(path):
    """Pages as they come from print shops and scanners: a CMYK JPEG, 16-bit PNGs in colour and grey, and a plain one."""
    path.parent.mkdir(parents=True, exist_ok=True)
    cmyk, plain = io.BytesIO(), io.BytesIO()
    Image.new('CMYK', (800, 1200), (0, 255, 255, 0)).save(cmyk, 'JPEG')
    Image.new('RGB', (800, 1200), (30, 60, 130)).save(plain, 'JPEG')
    pages = ('jpg', cmyk.getvalue()), ('png', png16((20, 90, 60))), ('png', png16((150,))), ('jpg', plain.getvalue())
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n, (ending, data) in enumerate(pages, 1): comic.writestr(f'{n:03}.{ending}', data)


def heic(path):
    """A HEIC page (as iPhones take pictures) between two JPEG ones, in a comic of its own: Android reads HEIC only
    from 9 on and only with a video decoder, so it may fail where the other kinds don't. Needs pillow-heif."""
    from pillow_heif import register_heif_opener
    register_heif_opener()
    path.parent.mkdir(parents=True, exist_ok=True)
    pages = ('jpg', 'JPEG', (170, 30, 30)), ('heic', 'HEIF', (40, 130, 60)), ('jpg', 'JPEG', (30, 60, 130))
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n, (ending, kind, colour) in enumerate(pages, 1):
            data = io.BytesIO()
            Image.new('RGB', (800, 1200), colour).save(data, kind)
            comic.writestr(f'{n:03}.{ending}', data.getvalue())


def rars(folder):
    """One of each kind, in colours of their own. The fourth is a ZIP in spite of its name. The fifth is to have a password:
    its test makes it anew each time (the step "protected comic"), from the plain one beside the folder."""
    kinds = (rar4, {}), (rar5, {}), (rar5, {'solid': True}), (None, {})
    colours = (170, 30, 30), (20, 90, 60), (30, 60, 130), (120, 30, 130)
    (folder / 'Rars 05.cbr').unlink(missing_ok=True)    # an earlier version of this made it here
    book(folder.parent / 'Rars 05.cbz', 'Rars 05', 4, (150, 90, 20))
    for n, ((make, how), colour) in enumerate(zip(kinds, colours), 1):
        path, words = folder / f'Rars 0{n}.cbr', f'Rars 0{n}'
        if make is None: book(path, words, 4, colour); continue
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(make(list(pictures(words, 4, colour)), **how))


def sevens(folder):
    """A CB7, a CBT, and a 7z called .cbz. The one with a password is made by the test, from the CBZ beside the folder."""
    folder.mkdir(parents=True, exist_ok=True)
    book(folder.parent / 'Sevens 04.cbz', 'Sevens 04', 4, (150, 90, 20))
    (folder / 'Sevens 01.cb7').write_bytes(seven_zip(pictures('Sevens 01', 4, (170, 30, 30))))
    with tarfile.open(folder / 'Sevens 02.cbt', 'w') as comic:
        for name, data in pictures('Sevens 02', 4, (20, 90, 60)):
            page = tarfile.TarInfo(name)
            page.size = len(data)
            comic.addfile(page, io.BytesIO(data))
    (folder / 'Sevens 03.cbz').write_bytes(seven_zip(pictures('Sevens 03', 4, (30, 60, 130))))


def zips(folder):
    """One of each kind, and one that isn't a kind the app can open. Those with a password are made by the test."""
    folder.mkdir(parents=True, exist_ok=True)
    for n, (how, colour) in enumerate(((zipfile.ZIP_BZIP2, (170, 30, 30)), (zipfile.ZIP_LZMA, (90, 90, 90))), 1):
        with zipfile.ZipFile(folder / f'Zips 0{n}.cbz', 'w', how) as comic:
            for name, data in pictures(f'Zips 0{n}', 4, colour): comic.writestr(name, data)
    # two chapters with Japanese names, as old programs wrote them
    chapters = ('第一', (20, 90, 60)), ('第二', (30, 60, 130))
    pages = [(f'{chapter}/{name}'.encode('shift_jis'), data) for chapter, colour in chapters for name, data in pictures('Zips 03', 2, colour)]
    (folder / 'Zips 03.cbz').write_bytes(zip_of(pages))
    book(folder.parent / 'Zips 04.cbz', 'Zips 04', 4, (120, 30, 130))
    book(folder.parent / 'Zips 05.cbz', 'Zips 05', 4, (150, 90, 20))


def pdfs(folder):
    """One with an upright page, a turned one, a very large one and a very long one; one that was only partly copied."""
    folder.mkdir(parents=True, exist_ok=True)
    pages = (612, 792, 0, (170, 30, 30), 'Papers 01, page 1'), (612, 792, 90, (20, 90, 60), 'page 2, turned'), (7200, 10800, 0, (30, 60, 130), 'page 3, very large'), (300, 3000, 0, (120, 30, 130), 'page 4, long')
    whole = pdf(pages)
    (folder / 'Papers 01.pdf').write_bytes(whole)
    (folder / 'Papers 02.pdf').write_bytes(whole[:300])


def scans(folder):
    """Two black-and-white scans, as scanning programs save them."""
    folder.mkdir(parents=True, exist_ok=True)
    (folder / 'Scans 01.pdf').write_bytes(scanned_pdf(((30, 60, 130), (120, 30, 130))))


def epub(path, title, words, kind=''):
    """Three chapters, with the words in every paragraph: a book opens where it was left, which can be anywhere. kind:
    old (EPUB 2, whose contents are in a file of another kind), fixed (pages of one size, each a colour), leftwards (read
    from right to left) or protected (with DRM: its chapters are noise, and it says that they are encrypted)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    xml, number = '<?xml version="1.0" encoding="utf-8"?>', 401 + len(kind)
    chapters = {n: f'{xml}<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter {n}</title></head><body>'
                f'<h1>{words}, chapter {n}</h1>' + f'<p>{words}: the old gate creaked in the evening wind.</p>' * 40 + '</body></html>' for n in range(1, 4)}
    if kind == 'fixed':
        chapters = {n: f'{xml}<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Page {n}</title><meta name="viewport" content="width=800, height=1200"/>'
                    f'<style>html, body {{ margin: 0; width: 800px; height: 1200px; background: {colour}; color: white; font-size: 80px }}</style></head>'
                    f'<body><p>{words}, page {n}</p></body></html>' for n, colour in ((1, '#aa1e1e'), (2, '#145a3c'), (3, '#1e3c82'))}
    version, spine, extra = '3.0', '', ''
    contents = '<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>'
    if kind == 'old': version, spine, contents = '2.0', ' toc="ncx"', '<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>'
    if kind == 'fixed': extra = '<meta property="rendition:layout">pre-paginated</meta>'
    if kind == 'leftwards': spine = ' page-progression-direction="rtl"'
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as file:
        file.writestr('mimetype', 'application/epub+zip', zipfile.ZIP_STORED)
        file.writestr('META-INF/container.xml', f'{xml}<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                      '<rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        file.writestr('book.opf', f'{xml}<package xmlns="http://www.idpf.org/2007/opf" version="{version}" unique-identifier="id">'
                      f'<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>{title}</dc:title><dc:language>en</dc:language>'
                      f'<dc:identifier id="id">urn:uuid:7d1c2a4e-0000-4000-8000-000000000{number}</dc:identifier>'
                      + ('' if kind == 'old' else '<meta property="dcterms:modified">2026-12-12T00:00:00Z</meta>') + extra + f'</metadata><manifest>{contents}'
                      + ''.join(f'<item id="c{n}" href="c{n}.xhtml" media-type="application/xhtml+xml"/>' for n in chapters)
                      + f'</manifest><spine{spine}>' + ''.join(f'<itemref idref="c{n}"/>' for n in chapters) + '</spine></package>')
        if kind == 'old':
            file.writestr('toc.ncx', f'{xml}<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head/><docTitle><text>{title}</text></docTitle><navMap>'
                          + ''.join(f'<navPoint id="n{n}" playOrder="{n}"><navLabel><text>Chapter {n}</text></navLabel><content src="c{n}.xhtml"/></navPoint>' for n in chapters)
                          + '</navMap></ncx>')
        else:
            file.writestr('nav.xhtml', f'{xml}<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">'
                          '<head><title>Contents</title></head><body><nav epub:type="toc"><ol>'
                          + ''.join(f'<li><a href="c{n}.xhtml">Chapter {n}</a></li>' for n in chapters) + '</ol></nav></body></html>')
        if kind == 'protected':
            file.writestr('META-INF/encryption.xml', f'{xml}<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">'
                          + ''.join('<enc:EncryptedData><enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes256-cbc"/>'
                                    f'<enc:CipherData><enc:CipherReference URI="c{n}.xhtml"/></enc:CipherData></enc:EncryptedData>' for n in chapters) + '</encryption>')
        for n, text in chapters.items(): file.writestr(f'c{n}.xhtml', random.Random(n).randbytes(4000) if kind == 'protected' else text)


PANELS = (170, 30, 30), (20, 90, 60), (30, 60, 130), (120, 30, 130)


def panels(path):
    """For the reader's Panels mode: a page of four panels, each mostly in a colour of its own (PANELS, in the order they
    are read from left to right), a page that is one picture, and a page of two panels."""
    path.parent.mkdir(parents=True, exist_ok=True)
    four = [(40, 40, 390, 590), (410, 40, 760, 590), (40, 610, 390, 1160), (410, 610, 760, 1160)]
    pages = zip(four, PANELS), [((-10, -10, 810, 1210), (150, 90, 20))], [((40, 40, 760, 590), PANELS[2]), ((40, 610, 760, 1160), PANELS[0])]
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_STORED) as comic:
        for n, page in enumerate(pages, 1):
            picture = Image.new('RGB', (800, 1200), 'white')
            for i, (box, colour) in enumerate(page): panel(picture, box, colour, random.Random(10 * n + i))
            data = io.BytesIO()
            picture.save(data, 'JPEG', quality=90)
            comic.writestr(f'{n:03}.jpg', data.getvalue())


def panel(picture, box, colour, chance):
    """A frame with something like a drawing in it: a few small shapes with outlines, on the colour."""
    left, top, right, bottom = box
    inside = Image.new('RGB', (right - left, bottom - top), colour)
    draw = ImageDraw.Draw(inside)
    for _ in range(9):
        size, x, y = chance.randint(30, 80), chance.randint(0, inside.width), chance.randint(0, inside.height)
        draw.ellipse((x, y, x + size, y + size), tuple(chance.randint(0, 255) for _ in range(3)), 'black', 3)
    picture.paste(inside, (left, top))
    ImageDraw.Draw(picture).rectangle(box, outline='black', width=4)


for series, colour in (('Alpha', (20, 90, 60)), ('Beta', (30, 60, 130))):
    for n in (1, 2, 3):
        pages = 16 if (series, n) == ('Beta', 1) else 8    # long enough to have pages that aren't loaded ahead
        book(HERE / 'Changed Files' / series / f'{series} 0{n}.cbz', f'{series} 0{n}\nOLD', pages, colour)
book(HERE / 'new' / 'Alpha 01.cbz', 'Alpha 01\nNEW', 3, (170, 30, 30))
# 3 MB: at 60 KB a second there is time to do something while it comes. The same each time, so as not to be another file
book(HERE / 'large' / 'Large 01.cbz', 'Large 01', 4, (90, 60, 20), noise=750_000)
formats(HERE / 'formats' / 'Formats' / 'Formats 01.cbz')
heic(HERE / 'formats' / 'Heic' / 'Heic 01.cbz')
prints(HERE / 'formats' / 'Prints' / 'Prints 01.cbz')
# our own pages, named after a well-known manga so that Find details has something to find online
book(HERE / 'finder' / 'Akira' / 'Akira 01.cbz', 'Not Akira', 3, (90, 90, 100))
# a Western comic for ComicVine's books one by one (our own pages under its name)
for n in (1, 2):
    book(HERE / 'finder' / 'Saga' / f'Saga {n:03}.cbz', f'Not Saga #{n}', 2, (100, 90, 90))
# a library of its own for looking up many series at once: two that can be found, one that can't
for name in ('Akira', 'Yotsuba', 'Lilies of Nowhere Qx'):
    book(HERE / 'finder' / 'Finder Shelf' / name / f'{name} 01.cbz', f'Not {name}', 2, (90, 100, 90))
rars(HERE / 'rars' / 'Rars')
sevens(HERE / 'sevens' / 'Sevens')
zips(HERE / 'zips' / 'Zips')
book(HERE / 'sent' / 'Sent 01.cbz', 'Sent 01', 4, (60, 30, 120))
(HERE / 'sent' / 'Photo.jpg').write_bytes(next(iter(pictures('A photo', 1, (90, 90, 90))))[1])
pdfs(HERE / 'pdfs' / 'Papers')
scans(HERE / 'pdfs' / 'Scans')
epub(HERE / 'epub' / 'Gate' / 'Gate 01.epub', 'Gate 01', 'The first version')
epub(HERE / 'new' / 'Gate 01.epub', 'Gate 01', 'The second version')
for n, kind in enumerate(('', 'old', 'fixed', 'leftwards', 'protected'), 1): epub(HERE / 'epubs' / 'Novels' / f'Novels 0{n}.epub', f'Novels 0{n}', f'Novel {n}', kind)
panels(HERE / 'panels' / 'Frames' / 'Frames 01.cbz')
print(f'made in {HERE}')
