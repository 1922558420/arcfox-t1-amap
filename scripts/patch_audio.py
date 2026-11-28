"""Update the two verified navigation-audio usage instructions in the base APK."""
import argparse
import hashlib
import struct
import zlib
from pathlib import Path
from zipfile import ZipFile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('offsets', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    with ZipFile(args.apk) as archive:
        dex = bytearray(archive.read('classes21.dex'))
    if dex[12:32] != hashlib.sha1(dex[32:]).digest() or struct.unpack_from('<I', dex, 8)[0] != zlib.adler32(dex[12:]):
        raise ValueError('Original DEX header checksums do not match')
    offsets = args.offsets.read_text().splitlines()
    if len(offsets) != 2:
        raise ValueError('Expected two navigation-audio instructions')
    for line in offsets:
        raw_offset, raw_register, method = line.split(maxsplit=2)
        offset, register = int(raw_offset), int(raw_register)
        if dex[offset:offset + 4] != bytes((0x13, register, 12, 0)):
            raise ValueError(f'Unexpected instruction in {method} at {offset}')
        struct.pack_into('<h', dex, offset + 2, 18)
    dex[12:32] = hashlib.sha1(dex[32:]).digest()
    struct.pack_into('<I', dex, 8, zlib.adler32(dex[12:]))
    args.output.write_bytes(dex)


if __name__ == '__main__':
    main()
