#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0

ui_print "- Morphe Mount (kingD2N)"
ui_print "- YouTube + YouTube Music tanpa CorePatch"

mkdir -p /data/adb/morphe

# All-in-one: APK Morphe ikut dalam modul ($MODPATH/apks). Salin ke /data/adb/morphe
# lalu hapus dari modul supaya tidak tersimpan dua kali.
n=0
if [ -d "$MODPATH/apks" ]; then
  for a in "$MODPATH"/apks/*.apk; do
    [ -f "$a" ] || continue
    if cp -f "$a" /data/adb/morphe/; then
      ui_print "  disalin: $(basename "$a")"
      n=$((n + 1))
    fi
  done
  rm -rf "$MODPATH/apks"
fi
[ "$n" = 0 ] && ui_print "- Mode manual: taruh APK Morphe di /data/adb/morphe"

cat > /data/adb/morphe/BACA.txt <<'TXT'
APK Morphe ada di folder ini (/data/adb/morphe/) dan di-mount di atas aplikasi stok.

Syarat (satu kali):
  1. Pasang aplikasi STOK (YouTube / YouTube Music resmi) dari Play Store,
     versinya SAMA dengan APK Morphe (lihat nama berkas/catatan rilis).
  2. Matikan auto-update YouTube di Play Store supaya update stok tidak menimpa mount.

Setelah itu modul mount otomatis tiap boot. Tidak perlu CorePatch/Patch Inti N,
login Google tetap jalan tanpa MicroG.

Update: ganti APK di folder ini (atau flash zip modul baru), lalu tekan tombol
"Action" modul di KernelSU, atau reboot.

Log hasil mount: /data/adb/morphe/mount.log
TXT

# Mount langsung bila sistem hidup (KernelSU app) dan aplikasi stok sudah terpasang.
if command -v pm >/dev/null 2>&1; then
  ui_print "- Mencoba mount sekarang..."
  # shellcheck source=/dev/null
  . "$MODPATH/mountlib.sh"
  : > "$LOG" 2>/dev/null
  mount_all
  if grep -q '^.*OK ' "$LOG" 2>/dev/null; then
    ui_print "- Aktif sekarang (tersambung ke aplikasi stok)"
  else
    ui_print "- Belum ada yang ter-mount:"
    ui_print "  pasang YouTube/YT Music stok dari Play Store dulu,"
    ui_print "  lalu tekan Action modul ini atau reboot."
  fi
else
  ui_print "- Reboot untuk mengaktifkan (pastikan aplikasi stok sudah terpasang)"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh"  0 0 0755
set_perm "$MODPATH/action.sh"   0 0 0755
set_perm "$MODPATH/mountlib.sh" 0 0 0755
