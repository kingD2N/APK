#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Sembunyikan YouTube & YouTube Music dari Play Store ("detach"), supaya Play Store
# tidak menampilkan "Update tersedia" dan tidak meng-update stok di bawah APK Morphe.
#
# Memakai zygisk-detach (github.com/j-hc/zygisk-detach, Apache-2.0): pustaka Zygisk
# yang menyaring jawaban package manager di proses Play Store. Butuh Zygisk:
# Magisk dengan Zygisk aktif, atau KernelSU + modul Zygisk (ZygiskNext/ReZygisk/NeoZygisk).
#
# - zygisk-detach terpasang sendiri: aplikasi ditambahkan ke daftarnya, modul ini
#   tidak memuat pustakanya lagi (supaya tidak dobel).
# - belum terpasang: modul ini membawa pustaka & CLI-nya (folder detach/ di zip).
#
# Daftar aplikasi selalu di /data/adb/zygisk-detach/detach.bin (dibaca pustakanya).

DETACH_PKGS="com.google.android.youtube com.google.android.apps.youtube.music"
ZD_MODULE=/data/adb/modules/zygisk-detach

# zygisk-detach terpasang sendiri dan aktif?
zd_separate() {
  [ -d "$ZD_MODULE" ] && [ ! -f "$ZD_MODULE/remove" ] && [ ! -f "$ZD_MODULE/disable" ] && [ -x "$ZD_MODULE/detach" ]
}

# CLI detach yang dipakai: milik zygisk-detach bila ada, kalau tidak bawaan modul ini ($1 = folder modul).
detach_cli() {
  if zd_separate; then
    echo "$ZD_MODULE/detach"
  elif [ -x "$1/bin/detach" ]; then
    echo "$1/bin/detach"
  fi
}

# Ada pemuat Zygisk? (Magisk Zygisk, atau modul Zygisk untuk KernelSU)
zygisk_loader() {
  if command -v magisk >/dev/null 2>&1 && [ -z "$KSU" ]; then
    [ "$(magisk --sqlite "SELECT value FROM settings WHERE key='zygisk'" 2>/dev/null | sed -n 's/.*value=//p')" = 1 ]
    return
  fi
  for prop in /data/adb/modules/*/module.prop; do
    [ -f "$prop" ] || continue
    d=${prop%/module.prop}
    [ -f "$d/disable" ] || [ -f "$d/remove" ] && continue
    case "$(basename "$d")" in morphemount | zygisk-detach) continue ;; esac
    grep -qiE '^(id|name)=.*zygisk' "$prop" && return 0
  done
  return 1
}

# Detach semua aplikasi Morphe. $1 = folder modul ini (berisi bin/detach).
detach_apps() {
  cli=$(detach_cli "$1")
  [ -n "$cli" ] || return 1
  mkdir -p /data/adb/zygisk-detach
  # Menambah tanpa menghapus aplikasi lain di daftar; Play Store dihentikan supaya membaca ulang.
  "$cli" detach $DETACH_PKGS 2>&1
}

reattach_apps() {
  cli=$(detach_cli "$1")
  [ -n "$cli" ] || return 0
  for p in $DETACH_PKGS; do "$cli" reattach "$p" >/dev/null 2>&1; done
  return 0
}
