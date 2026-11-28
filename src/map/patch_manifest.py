import argparse
import copy
import shutil
import struct
import zipfile
from pathlib import Path


ANDROID_MANIFEST = 'AndroidManifest.xml'
AUTHORITY = 'com.byd.naviauto.mapprovider'
PREFIXED_AUTHORITY = 'com.autonavi.amapautp_' + AUTHORITY
PROVIDER = 'com.autosdk.drive.magspace.MagSpaceContentProvider'
NO_INDEX = 0xffffffff


def uint16(data, offset):
    return struct.unpack_from('<H', data, offset)[0]


def uint32(data, offset):
    return struct.unpack_from('<I', data, offset)[0]


def read_length(data, offset, utf8):
    first = data[offset] if utf8 else uint16(data, offset)
    width, mask = (1, 0x80) if utf8 else (2, 0x8000)
    if first & mask:
        second = data[offset + width] if utf8 else uint16(data, offset + width)
        return ((first & (mask - 1)) << (width * 8)) | second, offset + 2 * width
    return first, offset + width


def encode_length(length, utf8):
    width, mask = (1, 0x80) if utf8 else (2, 0x8000)
    if length < mask:
        return length.to_bytes(width, 'little')
    high, low = divmod(length, 1 << (width * 8))
    return (high | mask).to_bytes(width, 'little') + low.to_bytes(width, 'little')


class BinaryManifest:
    def __init__(self, data):
        self.data = data
        self.chunks = []
        offset = uint16(data, 2)
        while offset < len(data):
            kind, header_size, size = struct.unpack_from('<HHI', data, offset)
            if not 8 <= header_size <= size <= len(data) - offset:
                raise ValueError(f'Invalid AXML chunk at {offset}')
            chunk = data[offset:offset + size]
            self.chunks.append((kind, chunk))
            if kind == 1:
                self.read_strings(chunk, header_size)
            offset += size

    def read_strings(self, chunk, header_size):
        count, style_count, flags, string_start, style_start = struct.unpack_from('<5I', chunk, 8)
        self.utf8 = bool(flags & 0x100)
        self.flags = flags
        self.style_count = style_count
        self.string_offsets = list(struct.unpack_from(f'<{count}I', chunk, header_size))
        style_index = header_size + 4 * count
        self.style_offsets = chunk[style_index:style_index + 4 * style_count]
        self.string_gap = chunk[style_index + 4 * style_count:string_start]
        self.string_bytes = chunk[string_start:style_start or len(chunk)]
        self.style_bytes = chunk[style_start:] if style_start else b''
        self.strings = []
        for offset in self.string_offsets:
            length, start = read_length(self.string_bytes, offset, self.utf8)
            if self.utf8:
                length, start = read_length(self.string_bytes, start, True)
            width = 1 if self.utf8 else 2
            value = self.string_bytes[start:start + length * width]
            self.strings.append(value.decode('utf-8' if self.utf8 else 'utf-16-le'))

    def append_string(self, chunk, value):
        header_size = uint16(chunk, 2)
        header = bytearray(chunk[:header_size])
        encoding = 'utf-8' if self.utf8 else 'utf-16-le'
        encoded = value.encode(encoding)
        text = encode_length(len(value.encode('utf-16-le')) // 2, self.utf8)
        if self.utf8:
            text += encode_length(len(encoded), True)
        text += encoded + (b'\x00' if self.utf8 else b'\x00\x00')
        offsets = self.string_offsets + [len(self.string_bytes)]
        layout = struct.pack(f'<{len(offsets)}I', *offsets) + self.style_offsets + self.string_gap
        strings = self.string_bytes + text
        strings += bytes((-len(strings)) % 4)
        string_start = len(header) + len(layout)
        style_start = string_start + len(strings) if self.style_bytes else 0
        size = string_start + len(strings) + len(self.style_bytes)
        struct.pack_into('<6I', header, 4, size, len(offsets), self.style_count, self.flags & ~1, string_start, style_start)
        return bytes(header) + layout + strings + self.style_bytes

    def elements(self):
        for index, (kind, chunk) in enumerate(self.chunks):
            if kind != 0x102:
                continue
            tag = self.strings[uint32(chunk, 20)]
            start, size, count = struct.unpack_from('<HHH', chunk, 24)
            attributes = {}
            for i in range(count):
                offset = 16 + start + size * i
                key = self.strings[uint32(chunk, offset + 4)]
                raw = uint32(chunk, offset + 8)
                typed = uint32(chunk, offset + 16)
                value = self.strings[raw] if raw != NO_INDEX else self.strings[typed] if chunk[offset + 15] == 3 else typed
                attributes[key] = (value, offset)
            yield index, tag, attributes

    def fixed(self):
        targets = [(index, attrs) for index, tag, attrs in self.elements()
                   if tag == 'provider' and attrs.get('name', (None,))[0] == PROVIDER]
        if len(targets) != 1:
            raise ValueError('Expected exactly one map provider')
        index, attrs = targets[0]
        authority, offset = attrs['authorities']
        if authority != PREFIXED_AUTHORITY:
            raise ValueError(f'Unexpected map authority: {authority}')
        if any(AUTHORITY in str(attrs.get('authorities', ('',))[0]).split(';')
               for _, tag, attrs in self.elements() if tag == 'provider'):
            raise ValueError('Original authority is already declared')
        alias = f'{authority};{AUTHORITY}'
        chunks = []
        for chunk_index, (kind, chunk) in enumerate(self.chunks):
            if kind == 1:
                chunk = self.append_string(chunk, alias)
            if chunk_index == index:
                updated = bytearray(chunk)
                if uint32(chunk, offset + 8) != NO_INDEX:
                    struct.pack_into('<I', updated, offset + 8, len(self.strings))
                if chunk[offset + 15] != 3:
                    raise ValueError('Map authority does not use a direct string')
                struct.pack_into('<I', updated, offset + 16, len(self.strings))
                chunk = bytes(updated)
            chunks.append(chunk)
        header = bytearray(self.data[:uint16(self.data, 2)])
        struct.pack_into('<I', header, 4, len(header) + sum(map(len, chunks)))
        result = bytes(header) + b''.join(chunks)
        patched = BinaryManifest(result)
        for (_, tag, original), (_, fixed_tag, current) in zip(self.elements(), patched.elements(), strict=True):
            expected = (original | {'authorities': (alias, offset)}) if tag == 'provider' and original.get('name', (None,))[0] == PROVIDER else original
            if tag != fixed_tag or expected != current:
                raise ValueError(f'Unexpected declaration change in {tag}')
        return result


def should_remove_signature(name):
    folder, _, leaf = name.upper().rpartition('/')
    return folder == 'META-INF' and (leaf == 'MANIFEST.MF' or leaf.endswith(('.SF', '.RSA', '.DSA', '.EC')) or leaf.startswith('SIG-'))


def build(source, output, replacements):
    with zipfile.ZipFile(output, 'x', allowZip64=False) as dest:
        for member in source.infolist():
            if should_remove_signature(member.filename):
                continue
            entry = copy.copy(member)
            entry.extra = b''
            if entry.compress_type == zipfile.ZIP_STORED and not entry.is_dir():
                align = 4096 if entry.filename.endswith('.so') else 4
                header_end = dest.fp.tell() + 30 + len(entry.filename.encode('utf-8'))
                if header_end % align:
                    padding = (-(header_end + 4)) % align
                    entry.extra = struct.pack('<HH', 0xd935, padding) + bytes(padding)
            if member.filename in replacements:
                dest.writestr(entry, replacements[member.filename])
                continue
            with source.open(member) as original, dest.open(entry, 'w') as patched:
                shutil.copyfileobj(original, patched, 1024 * 1024)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('source', type=Path)
    parser.add_argument('output', type=Path, nargs='?')
    parser.add_argument('--navigation-dex', type=Path)
    parser.add_argument('--instrument-dex', type=Path)
    args = parser.parse_args()
    with zipfile.ZipFile(args.source) as archive:
        manifest = BinaryManifest(archive.read(ANDROID_MANIFEST))
        for _, tag, attrs in manifest.elements():
            if tag in {'manifest', 'uses-sdk', 'provider'}:
                print(tag, {name: value for name, (value, _) in attrs.items()})
        if args.output:
            replacements = {ANDROID_MANIFEST: manifest.fixed()}
            if args.navigation_dex:
                replacements['classes21.dex'] = args.navigation_dex.read_bytes()
            if args.instrument_dex:
                replacements['classes22.dex'] = args.instrument_dex.read_bytes()
            build(archive, args.output, replacements)


if __name__ == '__main__':
    main()
