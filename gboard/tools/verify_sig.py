#!/usr/bin/env python3
"""Check that a stock APK (or the base APK inside a bundle) is signed with an expected certificate.

usage: verify_sig.py <apk|apkm|xapk|apks> <sha256>[,<sha256>...]
"""
import hashlib
import io
import struct
import sys
import zipfile

BLOCK_IDS = (0x7109871A, 0xF05368C0, 0x1B93AD61)  # v2, v3, v3.1


def base_apk(path):
    d = open(path, "rb").read()
    with zipfile.ZipFile(io.BytesIO(d)) as z:
        if "AndroidManifest.xml" in z.namelist():
            return d
        apks = [i for i in z.infolist() if i.filename.endswith(".apk")]
        base = [i for i in apks if i.filename.split("/")[-1] == "base.apk"]
        main = base[0] if base else max(apks, key=lambda i: i.file_size)
        return z.read(main)


def lp(b, o):
    n = struct.unpack_from("<I", b, o)[0]
    return b[o + 4:o + 4 + n], o + 4 + n


def certs(d):
    eocd = d.rfind(b"PK\x05\x06")
    cd = struct.unpack_from("<I", d, eocd + 16)[0]
    if d[cd - 16:cd] != b"APK Sig Block 42":
        return set()
    size = struct.unpack_from("<Q", d, cd - 24)[0]
    blk = d[cd - size - 8:cd]
    found, p = set(), 8
    while p < len(blk) - 24:
        n, i = struct.unpack_from("<QI", blk, p)
        if i in BLOCK_IDS:
            val = blk[p + 12:p + 8 + n]
            signers, _ = lp(val, 0)
            o = 0
            while o < len(signers):
                signer, o = lp(signers, o)
                sd, _ = lp(signer, 0)
                _, q = lp(sd, 0)            # digests
                cl, _ = lp(sd, q)           # certificates
                c = 0
                while c < len(cl):
                    cert, c = lp(cl, c)
                    found.add(hashlib.sha256(cert).hexdigest())
        p += 8 + n
    return found


if __name__ == "__main__":
    path, wanted = sys.argv[1], set(sys.argv[2].lower().split(","))
    try:
        got = certs(base_apk(path))
    except Exception as e:
        print(f"{path}: cannot read signature ({e})")
        sys.exit(1)
    ok = bool(got & wanted)
    print(f"{path}: signature {'OK (official)' if ok else 'NOT official'}; certs: {', '.join(sorted(g[:16] for g in got)) or 'none'}")
    sys.exit(0 if ok else 1)
