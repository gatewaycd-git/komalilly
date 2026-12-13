# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""PDF files with pages of one colour and a line of words, also with a password (RC4 with 128 bits, as PDF 1.4 has it)."""
import hashlib
import struct

PAD = bytes.fromhex('28BF4E5E4E758A4164004E56FFFA01082E2E00B6D0683E802F0CA9FE6453697A')
PERMISSIONS = -4    # everything is allowed, once it is open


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
    out, places = b'%PDF-1.4\n', []
    for n, part in enumerate(parts, 1):
        places.append(len(out))
        out += f'{n} 0 obj\n'.encode() + part + b'\nendobj\n'
    table = f'xref\n0 {len(parts) + 1}\n0000000000 65535 f \n' + ''.join(f'{at:010} 00000 n \n' for at in places)
    end = f'trailer\n<</Size {len(parts) + 1}/Root 1 0 R/ID[<{name.hex()}><{name.hex()}>]{locked}>>\nstartxref\n{len(out)}\n%%EOF\n'
    return out + (table + end).encode()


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
