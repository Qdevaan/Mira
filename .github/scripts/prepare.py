"""Lets Android make the app ready when it is installed.

An app brings a list of the code it uses most, so that this needn't be translated while somebody already scrolls through it. Since version 15,
Android reads that list while it installs an app, and not only some night later. But it looks for it in another place, and wants it in a newer
form, than Gradle writes it. So it is written down there once more.

prepare.py app.apk      adds it. What comes out has to be aligned and signed again
prepare.py app.apk -l   only says what is in it
"""
import struct
import sys
import zipfile
import zlib

OLD = 'assets/dexopt/baseline.prof'
NEW = 'assets/art-profile/baseline.prof'

HOT, AT_THE_START, LATER = 1, 2, 4


def read(data):
    """What Gradle wrote, in the form of Android 9: (name, checksum, number of methods, hot methods, classes, when they are used) of each dex file."""
    if data[:8] != b'pro\0' + b'010\0':
        sys.exit(f'The list has another form than expected: {data[:8]}')
    count, size, packed = struct.unpack('<BII', data[8:17])
    data = zlib.decompress(data[17:17 + packed])
    if len(data) != size:
        sys.exit('The list is damaged')
    at, heads, all_of_it = 0, [], []
    for _ in range(count):
        name, classes, hot, checksum, methods = struct.unpack('<HHIII', data[at:at + 16])
        at += 16
        heads.append((data[at:at + name].decode(), classes, hot, checksum, methods))
        at += name
    for name, classes, hot, checksum, methods in heads:
        region = data[at:at + hot]
        at += hot
        # Of each method only how far it is from the one before, and that nothing more is known about it
        if any(struct.unpack('<HH', region[n:n + 4])[1] for n in range(0, hot, 4)):
            sys.exit('The list says more about some methods than can be kept')
        kinds = data[at:at + classes * 2]
        at += classes * 2
        when = data[at:at + (methods * 2 + 7) // 8]
        at += len(when)
        all_of_it.append((name, checksum, methods, region, kinds, when))
    return all_of_it


def write(files, types):
    """The same in the form of Android 12 and later."""
    def key(name):
        return ('base.apk' if name == 'classes.dex' else 'base.apk!' + name).encode()

    about = struct.pack('<H', len(files))
    classes, methods = b'', b''
    for n, (name, checksum, count, hot, kinds, when) in enumerate(files):
        about += struct.pack('<IIIH', checksum, types[name], count, len(key(name))) + key(name)
        if kinds:
            classes += struct.pack('<HH', n, len(kinds) // 2) + kinds
        rest = struct.pack('<H', HOT | AT_THE_START | LATER) + when + hot
        methods += struct.pack('<HI', n, len(rest)) + rest
    parts = [(0, about, 0)] + [(kind, zlib.compress(part, 9), len(part)) for kind, part in ((2, classes), (3, methods)) if part]
    at = 12 + 16 * len(parts)
    head = b'pro\0' + b'015\0' + struct.pack('<I', len(parts))
    for kind, part, whole in parts:
        head += struct.pack('<IIII', kind, at, len(part), whole)
        at += len(part)
    return head + b''.join(part for _, part, _ in parts)


def main(path, look=False):
    with zipfile.ZipFile(path) as app:
        names = app.namelist()
        files = read(app.read(OLD))
        types = {}
        for name, checksum, methods, hot, kinds, _ in files:
            head = app.read(name)[:112]
            types[name], known = struct.unpack('<I', head[0x40:0x44])[0], struct.unpack('<I', head[0x58:0x5C])[0]
            if app.getinfo(name).CRC != checksum or known != methods:
                sys.exit(f'The list is not about this {name}')
            print(f'{name}: {len(hot) // 4} of {methods} methods and {len(kinds) // 2} classes are made ready')
    if look:
        print(NEW, 'is there' if NEW in names else 'is missing')
        return
    if NEW in names:
        sys.exit('It is there already')
    with zipfile.ZipFile(path, 'a') as app:
        entry = zipfile.ZipInfo(NEW, (1981, 1, 1, 1, 1, 2))
        entry.compress_type = zipfile.ZIP_DEFLATED
        app.writestr(entry, write(files, types))


main(sys.argv[1], '-l' in sys.argv)
