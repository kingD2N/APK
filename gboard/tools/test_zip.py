#!/usr/bin/env python3
"""Read every entry of an APK or bundle (and of the APKs inside a bundle) to check its CRC.

usage: test_zip.py <apk|apkm|xapk|apks>
"""
import io
import sys
import zipfile


def test(z, where):
    bad = []
    for i in z.infolist():
        try:
            data = z.read(i)
        except Exception as e:
            bad.append(f"{where}{i.filename}: {e}")
            continue
        if i.filename.endswith(".apk"):
            try:
                bad += test(zipfile.ZipFile(io.BytesIO(data)), f"{where}{i.filename}!")
            except zipfile.BadZipFile as e:
                bad.append(f"{where}{i.filename}: {e}")
    return bad


path = sys.argv[1]
try:
    bad = test(zipfile.ZipFile(path), "")
except zipfile.BadZipFile as e:
    bad = [str(e)]
print(f"{path}: {'all entries OK' if not bad else f'{len(bad)} corrupted entries'}")
for b in bad[:10]:
    print("  corrupted:", b)
sys.exit(1 if bad else 0)
