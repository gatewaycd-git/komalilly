# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""ZIP files as Python's own zipfile can't write them: with a password, in the way of WinZip (AES) or in the old one, and
with names in an old encoding. The pages are stored as they are."""
import hashlib
import hmac
import struct
from secrets import token_bytes
from zlib import crc32

from make_rar import aes_block, round_keys


def zip_of(pages, pack=lambda data: (0, data, b''), flag=0):
    """pages: (name as bytes, data); pack gives the method, what is stored, and the extra field."""
    body, listed = b'', b''
    for name, data in pages:
        method, stored, extra = pack(data)
        # a file with AES has its own check, and no checksum
        head = struct.pack('<HHHHHIIIHH', 51, flag, method, 0, 0x21, 0 if method == 99 else crc32(data), len(stored), len(data), len(name), len(extra))
        listed += b'PK\1\2' + struct.pack('<H', 51) + head + struct.pack('<HHHII', 0, 0, 0, 0, len(body)) + name + extra
        body += b'PK\3\4' + head + name + extra + stored
    count = len(pages)
    return body + listed + b'PK\5\6' + struct.pack('<HHHHIIH', 0, 0, count, count, len(listed), len(body), 0)


def zip_aes(pages, password):
    def pack(data):
        salt = token_bytes(16)
        keys = hashlib.pbkdf2_hmac('sha1', password.encode(), salt, 1000, 66)
        stream = round_keys(keys[:32])
        coded = bytearray()
        for n, at in enumerate(range(0, len(data), 16), 1):
            coded += bytes(a ^ b for a, b in zip(data[at:at + 16], aes_block(n.to_bytes(16, 'little'), stream)))
        check = hmac.new(keys[32:64], coded, 'sha1').digest()[:10]
        return 99, salt + keys[64:] + bytes(coded) + check, struct.pack('<HHH2sBH', 0x9901, 7, 2, b'AE', 3, 0)
    return zip_of([(name.encode(), data) for name, data in pages], pack, flag=1)


TABLE = []
for value in range(256):
    for _ in range(8): value = value >> 1 ^ (0xEDB88320 if value & 1 else 0)
    TABLE.append(value)


def zip_old(pages, password):
    def pack(data):
        a, b, c, out = 0x12345678, 0x23456789, 0x34567890, bytearray()

        def then(byte):
            nonlocal a, b, c
            a = a >> 8 ^ TABLE[(a ^ byte) & 255]
            b = ((b + (a & 255)) * 134775813 + 1) & 0xFFFFFFFF
            c = c >> 8 ^ TABLE[(c ^ b >> 24) & 255]
        for byte in password.encode(): then(byte)
        for byte in token_bytes(11) + bytes([crc32(data) >> 24]) + data:
            t = (c | 2) & 0xFFFF
            out.append(byte ^ (t * (t ^ 1) >> 8 & 255))
            then(byte)
        return 0, bytes(out), b''
    return zip_of([(name.encode(), data) for name, data in pages], pack, flag=1)
