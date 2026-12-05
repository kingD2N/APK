#!/usr/bin/env python3
"""Copy the APK Signing Block (v2/v3) from a stock APK into a patched, unsigned APK.

usage: keep_original_signature.py <stock.apk|.apkm|.xapk|.apks> <patched-unsigned.apk> <out.apk>
"""
import io
import struct
import sys
import zipfile

MAGIC = b"APK Sig Block 42"


def locate(d):
    eocd = d.rfind(b"PK\x05\x06", max(0, len(d) - 65557))
    if eocd < 0:
        sys.exit("not a zip file")
    cd = struct.unpack_from("<I", d, eocd + 16)[0]
    z64 = None
    if cd == 0xFFFFFFFF:
        loc = d.rfind(b"PK\x06\x07", 0, eocd)
        z64 = struct.unpack_from("<Q", d, loc + 8)[0]
        cd = struct.unpack_from("<Q", d, z64 + 48)[0]
    start = cd
    if d[cd - 16:cd] == MAGIC:
        size = struct.unpack_from("<Q", d, cd - 24)[0]
        start = cd - size - 8
    return start, cd, eocd, z64


def base_apk(path):
    d = open(path, "rb").read()
    if path.endswith(".apk"):
        return d
    with zipfile.ZipFile(io.BytesIO(d)) as z:
        apks = [i for i in z.infolist() if i.filename.endswith(".apk")]
        base = [i for i in apks if i.filename.split("/")[-1] == "base.apk"]
        main = base[0] if base else max(apks, key=lambda i: i.file_size)
        return z.read(main)


def main():
    stock, patched, out = sys.argv[1:4]
    s = base_apk(stock)
    s_start, s_cd, _, _ = locate(s)
    if s_start == s_cd:
        sys.exit("stock APK has no v2/v3 signing block")
    block = s[s_start:s_cd]

    p = open(patched, "rb").read()
    p_start, p_cd, _, _ = locate(p)
    p = p[:p_start] + p[p_cd:]          # drop an existing block, if any
    _, cd, eocd, z64 = locate(p)

    new = bytearray(p[:cd] + block + p[cd:])
    shift = len(block)
    new_cd = cd + shift
    struct.pack_into("<I", new, eocd + shift + 16, min(new_cd, 0xFFFFFFFF))
    if z64 is not None:
        struct.pack_into("<Q", new, z64 + shift + 48, new_cd)
        loc = bytes(new).rfind(b"PK\x06\x07", 0, eocd + shift)
        struct.pack_into("<Q", new, loc + 8, z64 + shift)

    open(out, "wb").write(new)
    print(f"signing block copied ({len(block)} bytes) -> {out}")


if __name__ == "__main__":
    main()
