# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Writes 7z files as the CB7 tests need them, without the 7-Zip program: all pages in one block, as 7-Zip does it, packed
(LZMA2), or stored and protected with a password (AES). The format: 7zFormat.txt in https://www.7-zip.org/sdk.html"""
import hashlib
import lzma
import struct
from secrets import token_bytes
from zlib import crc32

from make_rar import encrypted

ROUNDS = 19    # of the hash, as a power of two: what 7-Zip takes


def seven_zip(files, password=None):
    """files: their names and bytes."""
    files = list(files)
    whole = b''.join(data for _, data in files)
    if password:
        iv = token_bytes(16)
        packed = encrypted(whole, key_of(password), iv)
        coder = bytes([0x24]) + b'\x06\xF1\x07\x01' + number(18) + bytes([0x40 | ROUNDS, 0x0F]) + iv
    else:
        packed = lzma.compress(whole, lzma.FORMAT_RAW, filters=[{'id': lzma.FILTER_LZMA2, 'dict_size': 1 << 24}])
        coder = bytes([0x21, 0x21]) + number(1) + bytes([24])
    end, count = b'\x00', len(files)
    pack = b'\x06' + number(0) + number(1) + b'\x09' + number(len(packed)) + end
    unpack = b'\x07\x0B' + number(1) + b'\x00' + number(1) + coder + b'\x0C' + number(len(whole)) + end
    sizes = b''.join(number(len(data)) for _, data in files[:-1])
    checks = b'\x0A\x01' + b''.join(struct.pack('<I', crc32(data)) for _, data in files)
    parts = b'\x08\x0D' + number(count) + b'\x09' + sizes + checks + end
    names = b'\x00' + b''.join(name.encode('utf-16-le') + b'\x00\x00' for name, _ in files)
    listed = b'\x05' + number(count) + b'\x11' + number(len(names)) + names + end
    header = b'\x01\x04' + pack + unpack + parts + end + listed + end
    start = struct.pack('<QQI', len(packed), len(header), crc32(header))
    return b'7z\xBC\xAF\x27\x1C\x00\x04' + struct.pack('<I', crc32(start)) + start + packed + header


def number(value):
    """The first byte says with its highest bits how many come after it."""
    for more in range(8):
        if value < 1 << 7 * (more + 1):
            return bytes([0xFF00 >> more & 0xFF | value >> 8 * more]) + (value & (1 << 8 * more) - 1).to_bytes(more, 'little')
    return b'\xFF' + value.to_bytes(8, 'little')


def key_of(password):
    digest, password = hashlib.sha256(), password.encode('utf-16-le')
    for n in range(1 << ROUNDS): digest.update(password + n.to_bytes(8, 'little'))
    return digest.digest()
