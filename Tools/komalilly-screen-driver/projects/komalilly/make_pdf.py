# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""PDF files with pages of one colour and a line of words, also with a password (RC4 with 128 bits, as PDF 1.4 has it)."""
import base64
import hashlib
import struct

PAD = bytes.fromhex('28BF4E5E4E758A4164004E56FFFA01082E2E00B6D0683E802F0CA9FE6453697A')
PERMISSIONS = -4    # everything is allowed, once it is open
# two scans of 200 x 300 dots, "scan 1" and "scan 2" in white on black, made with jbig2enc as scanning programs do: the
# second with its letters kept apart from the page, in what the whole file shares
SCANS = (base64.b64decode(
    'AAAAADAAAQAAABMAAADIAAABLAAAAAAAAAAAAQAAAAAAASYAAQAAAKEAAADIAAABLAAAAAAAAAAAAAAD//3/Av7+/v9+yxZajLz/fJyWhg0Qr/'
    'ZD2XvQYuEvJpJAftkkwt82uSSfCNZFW+fb5quEbdPHPsMjgs52b1wKXwVoO/USPFmEKGz7Rzsc+PPJRYkIcRnlesRB3P6RPCdTTtqmoB/aU3YZ'
    'POLiwYzyhKzjr3Tmdanl+4IdQaZti4ggH6qJb69fIAZ//3//rA=='), b''), (base64.b64decode(
    'AAAAATAAAQAAABMAAADIAAABLAAAAAAAAAAAAAAAAAAAAgYiAAEAAAAhAAAAyAAAASwAAAAAAAAAAAAAAAAAAAKeGEeIZKCHf/+s'), base64.b64decode(
    'AAAAAAABAAAAAKQAAAP//f8C/v7+AAAAAgAAAAJSkikIEaEcxb2gHDafmCL/f/9TcGGHw5UT+5SU/d1/yQi5NnC8XdGl1qwOnF8AeATrQVumMy'
    'itfYwDCKi9a4FDaaIn0qXhJeGg1QoUF2bmKYerekjZzv4karnFLNgqPw38Vv9MPU+fSxns/tBpdXgscNdWkkx73wVWTiMbxZZ4AlepUdTOOxs8'
    'Zc79vnDn/tj/rA=='))


def pdf(pages, password=None):
    """pages: (width, height, how far it is turned, colour, words), the size in points."""
    name = hashlib.md5(repr(pages).encode()).digest()
    owner, key = lock(password, name) if password else (None, None)
    kids = ' '.join(f'{4 + 2 * n} 0 R' for n in range(len(pages)))
    parts = [b'<</Type/Catalog/Pages 2 0 R>>', f'<</Type/Pages/Count {len(pages)}/Kids[{kids}]>>'.encode(), b'<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>']
    for n, (width, height, turned, colour, words) in enumerate(pages):
        number = 5 + 2 * n
        red, green, blue = (f'{c / 255:.3f}' for c in colour)
        drawn = (f'{red} {green} {blue} rg 0 0 {width} {height} re f 1 g BT /F 1 Tf {width / 12} 0 0 {width / 12} {width / 10} {height * .8} Tm ({words}) Tj ET').encode()
        if key: drawn = rc4(hashlib.md5(key + struct.pack('<I', number)[:3] + bytes(2)).digest(), drawn)
        parts += [f'<</Type/Page/Parent 2 0 R/MediaBox[0 0 {width} {height}]/Rotate {turned}/Contents {number} 0 R/Resources<</Font<</F 3 0 R>>>>>>'.encode(),
                  f'<</Length {len(drawn)}>>stream\n'.encode() + drawn + b'\nendstream']
    locked = ''
    if key:
        user = rounds(rc4(key, hashlib.md5(PAD + name).digest()), key) + bytes(16)
        parts.append(f'<</Filter/Standard/V 2/R 3/Length 128/P {PERMISSIONS}/O<{owner.hex()}>/U<{user.hex()}>>>'.encode())
        locked = f'/Encrypt {len(parts)} 0 R'
    return written(parts, f'/ID[<{name.hex()}><{name.hex()}>]{locked}')


def written(parts, more=''):
    """The file with these parts, the first of them its catalog."""
    out, places = b'%PDF-1.4\n', []
    for n, part in enumerate(parts, 1):
        places.append(len(out))
        out += f'{n} 0 obj\n'.encode() + part + b'\nendobj\n'
    table = f'xref\n0 {len(parts) + 1}\n0000000000 65535 f \n' + ''.join(f'{at:010} 00000 n \n' for at in places)
    end = f'trailer\n<</Size {len(parts) + 1}/Root 1 0 R{more}>>\nstartxref\n{len(out)}\n%%EOF\n'
    return out + (table + end).encode()


def scanned_pdf(colours):
    """A page for each of SCANS, as JBIG2. What is black in it is shown in that colour: a page that stays white is told."""
    kids = ' '.join(f'{3 + 4 * n} 0 R' for n in range(len(SCANS)))
    parts = [b'<</Type/Catalog/Pages 2 0 R>>', f'<</Type/Pages/Count {len(SCANS)}/Kids[{kids}]>>'.encode()]
    drawn = b'q 400 0 0 600 0 0 cm /I Do Q'
    for n, ((page, shared), colour) in enumerate(zip(SCANS, colours)):
        number = 3 + 4 * n
        letters = f'/DecodeParms<</JBIG2Globals {number + 3} 0 R>>' if shared else ''
        parts += [f'<</Type/Page/Parent 2 0 R/MediaBox[0 0 400 600]/Contents {number + 1} 0 R/Resources<</XObject<</I {number + 2} 0 R>>>>>>'.encode(),
                  f'<</Length {len(drawn)}>>stream\n'.encode() + drawn + b'\nendstream',
                  f'<</Type/XObject/Subtype/Image/Width 200/Height 300/ColorSpace[/Indexed/DeviceRGB 1<{bytes(colour).hex()}ffffff>]/BitsPerComponent 1'
                  f'/Filter/JBIG2Decode{letters}/Length {len(page)}>>stream\n'.encode() + page + b'\nendstream',
                  f'<</Length {len(shared)}>>stream\n'.encode() + shared + b'\nendstream']
    return written(parts)


def lock(password, name):
    """What the file says of its owner's password, and the key for what is in it."""
    padded = (password.encode() + PAD)[:32]
    key = hashlib.md5(padded).digest()
    for _ in range(50): key = hashlib.md5(key).digest()
    owner = rounds(rc4(key, padded), key)
    key = hashlib.md5(padded + owner + struct.pack('<i', PERMISSIONS) + name).digest()
    for _ in range(50): key = hashlib.md5(key).digest()
    return owner, key


def rounds(data, key):
    for n in range(1, 20): data = rc4(bytes(b ^ n for b in key), data)
    return data


def rc4(key, data):
    box, j, out = list(range(256)), 0, bytearray()
    for i in range(256):
        j = (j + box[i] + key[i % len(key)]) & 255
        box[i], box[j] = box[j], box[i]
    i = j = 0
    for byte in data:
        i = (i + 1) & 255
        j = (j + box[i]) & 255
        box[i], box[j] = box[j], box[i]
        out.append(byte ^ box[(box[i] + box[j]) & 255])
    return bytes(out)
