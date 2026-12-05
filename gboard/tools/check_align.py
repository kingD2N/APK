#!/usr/bin/env python3
"""Check that uncompressed native libs are page aligned (4 KB minimum, 16 KB reported)
and that an uncompressed resources.arsc is 4-byte aligned, as Android requires to install.

usage: check_align.py <apk>
"""
import struct
import sys
import zipfile

path = sys.argv[1]
bad, stored_libs, not16 = [], 0, 0
with open(path, "rb") as f, zipfile.ZipFile(path) as z:
    for i in z.infolist():
        if i.compress_type != zipfile.ZIP_STORED:
            continue
        f.seek(i.header_offset)
        hdr = f.read(30)
        name_len, extra_len = struct.unpack_from("<HH", hdr, 26)
        data = i.header_offset + 30 + name_len + extra_len
        if i.filename.endswith(".so"):
            stored_libs += 1
            if data % 4096:
                bad.append(f"{i.filename} @ {data}")
            elif data % 16384:
                not16 += 1
        elif i.filename == "resources.arsc" and data % 4:
            bad.append(f"resources.arsc @ {data}")

print(f"{path}: {stored_libs} uncompressed libs, {len(bad)} misaligned, {not16} only 4 KB aligned")
for b in bad[:10]:
    print("  misaligned:", b)
sys.exit(1 if bad else 0)
