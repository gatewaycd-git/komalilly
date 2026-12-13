# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Writes RAR files as the CBR tests need them, without the RAR program: nothing in them is packed, as in many a comic.
RAR 4 or 5, solid or not, RAR 5 also protected with a password. The format: https://www.rarlab.com/technote.htm"""
import hashlib
import struct
from zlib import crc32


def rar4(files, solid=False):
    """files: their names and bytes."""
    def block(kind, flags, fields, data=b''):
        header = struct.pack('<BHH', kind, flags, 7 + len(fields)) + fields
        return struct.pack('<H', crc32(header) & 0xFFFF) + header + data

    out = b'Rar!\x1a\x07\x00' + block(0x73, 8 if solid else 0, bytes(6))
    for n, (name, data) in enumerate(files):
        name = name.replace('/', '\\').encode()
        fields = struct.pack('<IIBIIBBHI', len(data), len(data), 2, crc32(data), 0x5B210000, 20, 0x30, len(name), 0x20) + name
        out += block(0x74, 0x8000 | (0x10 if solid and n else 0), fields, data)
    return out + block(0x7B, 0x4000, b'')


def rar5(files, solid=False, password=None):
    out = b'Rar!\x1a\x07\x01\x00' + block5(1, number(4 if solid else 0))
    salt = bytes(range(16))
    key, check = key_and_check(password, salt) if password else (None, None)
    for n, (name, data) in enumerate(files):
        name = name.encode()
        fields = (number(4) + number(len(data)) + number(0x20) + struct.pack('<I', crc32(data)) + number(0x40 if solid and n else 0)
                  + number(0) + number(len(name)) + name)
        extra = b''
        if password:
            iv = hashlib.sha256(name).digest()[:16]
            extra = number(1) + number(0) + number(1) + bytes([ROUNDS]) + salt + iv + check
            extra = number(len(extra)) + extra
            data = encrypted(data, key, iv)
        out += block5(2, fields, extra, data)
    return out + block5(5, number(0))


ROUNDS = 10    # of the hash, as a power of two


def number(value):
    out = bytearray()
    while value > 127: out.append(value & 127 | 128); value >>= 7
    return bytes(out + bytes([value]))


def block5(kind, fields, extra=b'', data=b''):
    head = number(kind) + number((1 if extra else 0) | (2 if data else 0))
    if extra: head += number(len(extra))
    if data: head += number(len(data))
    head += fields + extra
    head = number(len(head)) + head
    return struct.pack('<I', crc32(head)) + head + data


def key_and_check(password, salt):
    def rounds(more): return hashlib.pbkdf2_hmac('sha256', password.encode(), salt, (1 << ROUNDS) + more)
    check = bytearray(8)
    for n, value in enumerate(rounds(32)): check[n % 8] ^= value
    return rounds(0), bytes(check) + hashlib.sha256(check).digest()[:4]


def encrypted(data, key, iv):
    """AES-256 in CBC mode, as Python itself has none."""
    data += bytes(-len(data) % 16)
    keys, out = round_keys(key), bytearray()
    for at in range(0, len(data), 16):
        iv = aes_block(bytes(a ^ b for a, b in zip(data[at:at + 16], iv)), keys)
        out += iv
    return bytes(out)


def doubled(x): return (x << 1 ^ (0x1B if x & 128 else 0)) & 255


def s_box():
    box, p, q = [0x63] * 256, 1, 1
    while True:
        p ^= doubled(p)
        q ^= q << 1; q ^= q << 2; q ^= q << 4; q &= 255
        if q & 128: q ^= 9
        box[p] = (q ^ turned(q, 1) ^ turned(q, 2) ^ turned(q, 3) ^ turned(q, 4)) ^ 0x63
        if p == 1: return box


def turned(x, by): return (x << by | x >> 8 - by) & 255


BOX = s_box()


def round_keys(key):
    words, round_number = [list(key[n:n + 4]) for n in range(0, 32, 4)], 1
    for n in range(8, 60):
        word = words[-1]
        if n % 8 == 0:
            word = [BOX[b] for b in word[1:] + word[:1]]
            word[0] ^= round_number; round_number = doubled(round_number)
        elif n % 8 == 4: word = [BOX[b] for b in word]
        words.append([a ^ b for a, b in zip(words[-8], word)])
    return [sum(words[n:n + 4], []) for n in range(0, 60, 4)]


def aes_block(block, keys):
    state = [a ^ b for a, b in zip(block, keys[0])]
    for key in keys[1:]:
        state = [BOX[state[(n + 4 * (n % 4)) % 16]] for n in range(16)]
        if key is not keys[-1]:
            mixed = []
            for at in range(0, 16, 4):
                a = state[at:at + 4]; everything = a[0] ^ a[1] ^ a[2] ^ a[3]
                mixed += [a[n] ^ everything ^ doubled(a[n] ^ a[(n + 1) % 4]) for n in range(4)]
            state = mixed
        state = [a ^ b for a, b in zip(state, key)]
    return bytes(state)
