#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0

SKIPUNZIP=0

ui_print "- Morphe Mount (kingD2N)"
ui_print "- YouTube + YouTube Music tanpa CorePatch, tanpa MicroG"

MORPHE_DIR=/data/adb/morphe
mkdir -p "$MORPHE_DIR/stock"

# All-in-one: APK Morphe ($MODPATH/apks) dan APK stok resmi versi yang sama
# ($MODPATH/stock) disalin ke /data/adb/morphe, lalu dihapus dari modul supaya
# tidak tersimpan dua kali.
n=0
if [ -d "$MODPATH/apks" ]; then
  for f in "$MODPATH"/apks/*; do
    [ -f "$f" ] || continue
    if cp -f "$f" "$MORPHE_DIR/"; then
      case "$f" in *.apk) ui_print "  Morphe: $(basename "$f")"; n=$((n + 1)) ;; esac
    else
      ui_print "! Gagal menyalin $(basename "$f") (ruang penyimpanan penuh?)"
    fi
  done
  rm -rf "$MODPATH/apks"
fi
if [ -d "$MODPATH/stock" ]; then
  for f in "$MODPATH"/stock/*.apk; do
    [ -f "$f" ] || continue
    cp -f "$f" "$MORPHE_DIR/stock/" && ui_print "  stok:   $(basename "$f")"
  done
  rm -rf "$MODPATH/stock"
fi
[ "$n" = 0 ] && ui_print "- Mode manual: taruh APK Morphe di $MORPHE_DIR"

cat > "$MORPHE_DIR/BACA.txt" <<'TXT'
Morphe Mount (kingD2N)

Folder ini berisi:
  <paket>.apk          APK Morphe, di-mount di atas aplikasi stok
  <paket>.versioncode  versi stok yang cocok
  stock/<paket>.apk    APK stok resmi Google versi yang sama

Modul memasang sendiri YouTube / YouTube Music stok versi yang cocok bila
aplikasinya belum ada, versinya beda (mis. sudah di-update Play Store) atau
terpasang sebagai split APK. Data dan login tetap disimpan. Pengecekan ini
jalan setiap boot dan setiap tombol Action ditekan.

Tidak perlu CorePatch/Patch Inti N, tidak perlu MicroG.

Update: flash zip modul yang baru (KernelSU/Magisk memberi tahu bila ada),
atau tekan tombol Action modul setelah mengganti APK di folder ini.

Log: /data/adb/morphe/mount.log
TXT

# Pasang stok & mount langsung bila sistem hidup (dipasang dari aplikasi KernelSU/Magisk).
if command -v pm >/dev/null 2>&1 && [ "$(getprop sys.boot_completed)" = 1 ]; then
  ui_print "- Memasang dan me-mount sekarang..."
  # shellcheck source=/dev/null
  . "$MODPATH/mountlib.sh"
  : > "$LOG" 2>/dev/null
  MORPHE_UI=1
  mount_all
  MORPHE_UI=""
  if grep -q 'OK ' "$LOG" 2>/dev/null; then
    ui_print "- Aktif sekarang. Buka YouTube / YouTube Music."
  else
    ui_print "! Belum ada yang ter-mount, lihat $LOG"
  fi
  if grep -q 'GAGAL' "$LOG" 2>/dev/null; then
    ui_print "! Ada yang gagal, kirim isi $LOG"
  fi
else
  ui_print "- Reboot untuk mengaktifkan"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$MODPATH/mountlib.sh" 0 0 0755
