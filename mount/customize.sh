#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
ui_print "- Morphe Mount (kingD2N)"
ui_print "- Mount YouTube / YouTube Music Morphe tanpa CorePatch"

mkdir -p /data/adb/morphe
cat > /data/adb/morphe/BACA.txt <<'TXT'
Letakkan APK Morphe di folder ini (/data/adb/morphe/).
Nama berkas menentukan aplikasinya:
  - YouTube        -> nama mengandung "YouTube"       (mis. YouTube-21.x-ROOT.apk)
  - YouTube Music  -> nama mengandung "YouTube Music" (mis. YouTube-Music-8.x-ROOT.apk)

Langkah:
  1. Pasang dulu aplikasi STOK (YouTube / YouTube Music resmi) dari Play Store.
     Versinya harus SAMA dengan versi APK Morphe (lihat nama berkasnya).
  2. Taruh APK Morphe di folder ini.
  3. Reboot, ATAU tekan tombol "Action" modul ini di KernelSU untuk mount tanpa reboot.

Penting:
  - Matikan auto-update YouTube di Play Store, supaya update stok tidak menimpa mount.
  - Tanda tangan tidak perlu dimatikan (tanpa CorePatch / Patch Inti N).
  - Login Google tetap jalan tanpa MicroG.

Log hasil mount: /data/adb/morphe/mount.log
TXT

ui_print "- Folder /data/adb/morphe sudah dibuat"
ui_print "- Taruh APK Morphe di sana, lalu reboot atau tekan Action"

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh"   0 0 0755
set_perm "$MODPATH/action.sh"    0 0 0755
set_perm "$MODPATH/mountlib.sh"  0 0 0755
