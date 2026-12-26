#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Mount APK Morphe (YouTube / YouTube Music) di atas aplikasi stok resmi.
#
# Aplikasi stok terpasang normal, jadi tanda tangan Google-nya yang tercatat di
# sistem. APK Morphe hanya di-mount di atas base.apk-nya: login Google tetap jalan
# TANPA MicroG dan TANPA mematikan verifikasi tanda tangan (CorePatch/Patch Inti N).
#
# Mount hanya benar kalau versi stok yang terpasang PERSIS sama dengan APK Morphe.
# Karena itu modul membawa APK stok resmi versi yang sama dan memasangnya sendiri bila:
#   - aplikasinya belum terpasang,
#   - versinya beda (mis. Play Store sudah meng-update-nya),
#   - terpasang sebagai split APK dari Play Store.
#
# Isi /data/adb/morphe/:
#   <paket>.apk              APK Morphe (di-mount)
#   <paket>.versioncode      versionCode stok yang cocok dengan APK Morphe
#   stock/<paket>.apk        APK stok resmi Google, versi yang sama

MORPHE_DIR=/data/adb/morphe
LOG=$MORPHE_DIR/mount.log
PKG_YT=com.google.android.youtube
PKG_YTM=com.google.android.apps.youtube.music

log() {
  echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG" 2>/dev/null
  # Saat dipasang dari aplikasi KernelSU/Magisk, tampilkan juga di layar pemasangan.
  if [ -n "$MORPHE_UI" ] && command -v ui_print >/dev/null 2>&1; then ui_print "  $*"; fi
}

# Jalankan perintah di mount namespace global (milik init), supaya mount terlihat
# oleh aplikasi. Penting saat dipanggil dari aplikasi KernelSU/Magisk atau dari su,
# yang bisa berjalan di namespace sendiri.
gns() {
  if [ -z "$GNS_CHECKED" ]; then
    GNS_CHECKED=1
    GNS=""
    if command -v nsenter >/dev/null 2>&1 && nsenter -t 1 -m -- true 2>/dev/null; then
      GNS="nsenter -t 1 -m --"
    fi
  fi
  $GNS "$@"
}

app_name() {
  case "$1" in
    "$PKG_YTM") echo "YouTube Music" ;;
    "$PKG_YT") echo "YouTube" ;;
    *) echo "$1" ;;
  esac
}

# versionCode paket yang terpasang, kosong kalau belum terpasang.
installed_code() {
  pm list packages --show-versioncode "$1" 2>/dev/null \
    | grep -m1 "^package:$1 " | sed -n 's/.*versionCode:\([0-9]*\).*/\1/p'
}

base_path() {
  pm path "$1" 2>/dev/null | grep -m1 'base\.apk$' | sed 's/^package://'
}

apk_count() {
  pm path "$1" 2>/dev/null | grep -c '^package:'
}

is_system_app() {
  pm list packages -s 2>/dev/null | grep -qx "package:$1"
}

# Lepas semua mount di atas base.apk paket ini (mount lama bisa bertumpuk).
unmount_pkg() {
  b=$(base_path "$1")
  [ -n "$b" ] || return 0
  n=0
  while gns grep -qF " $b " /proc/self/mountinfo 2>/dev/null && [ "$n" -lt 5 ]; do
    gns umount -l "$b" 2>/dev/null
    n=$((n + 1))
  done
  return 0
}

# Pasang APK stok bawaan modul ($MORPHE_DIR/stock/<paket>.apk).
install_stock() {
  pkg=$1
  stock=$MORPHE_DIR/stock/$pkg.apk
  if [ ! -f "$stock" ]; then
    log "GAGAL $(app_name "$pkg"): APK stok tidak ada di modul, pasang stok versi yang sama secara manual"
    return 1
  fi
  unmount_pkg "$pkg"
  am force-stop "$pkg" 2>/dev/null

  # pm install membaca berkas lewat system_server: /data/local/tmp bisa dibaca, /data/adb tidak.
  tmp=/data/local/tmp/morphe-stock-$pkg.apk
  cp -f "$stock" "$tmp" || { log "GAGAL salin APK stok $pkg"; return 1; }
  chmod 0644 "$tmp"
  chcon u:object_r:shell_data_file:s0 "$tmp" 2>/dev/null

  # --update-ownership (Android 14+): installer lain (Play Store) butuh konfirmasi dulu
  # sebelum meng-update, jadi Play Store tidak diam-diam menimpa versi ini.
  uo=""
  pm help 2>&1 | grep -q 'update-ownership' && uo="--update-ownership"

  out=$(pm install $uo -r -d "$tmp" 2>&1)
  case "$out" in
    *Success*) ;;
    *)
      # Versi terpasang lebih baru (downgrade ditolak di build user): lepas versi itu, data tetap.
      if is_system_app "$pkg"; then
        log "$(app_name "$pkg"): hapus update sistem yang lebih baru"
        pm uninstall-system-updates "$pkg" >/dev/null 2>&1 || pm uninstall -k "$pkg" >/dev/null 2>&1
      else
        log "$(app_name "$pkg"): lepas versi yang lebih baru (data tetap disimpan)"
        pm uninstall -k --user 0 "$pkg" >/dev/null 2>&1
      fi
      out=$(pm install $uo -r "$tmp" 2>&1)
      ;;
  esac
  rm -f "$tmp"
  case "$out" in
    *Success*)
      log "stok $(app_name "$pkg") dipasang (versionCode $(installed_code "$pkg"))"
      return 0
      ;;
  esac
  log "GAGAL pasang stok $(app_name "$pkg"): $(echo "$out" | tail -n1)"
  return 1
}

# Mount satu APK Morphe ($1) di atas aplikasi stok paket $2.
mount_one() {
  apk=$1
  pkg=$2
  name=$(app_name "$pkg")
  [ -f "$apk" ] || return 1

  target=$(cat "$MORPHE_DIR/$pkg.versioncode" 2>/dev/null)
  cur=$(installed_code "$pkg")
  count=$(apk_count "$pkg")

  need=""
  if [ -z "$cur" ]; then
    need="belum terpasang"
  elif [ -n "$target" ] && [ "$cur" != "$target" ]; then
    need="versi beda (terpasang $cur, perlu $target)"
  elif [ "${count:-0}" -gt 1 ]; then
    need="terpasang sebagai split APK dari Play Store"
  fi
  if [ -n "$need" ]; then
    if [ -f "$MORPHE_DIR/stock/$pkg.apk" ]; then
      log "$name: $need -> pasang stok versi yang cocok"
      install_stock "$pkg" || return 1
    elif [ -z "$cur" ]; then
      log "lewati $name: belum terpasang dan modul tidak membawa APK stok"
      return 1
    else
      log "PERINGATAN $name: $need, modul tidak membawa APK stok; mount tetap dicoba"
    fi
  fi

  base=$(base_path "$pkg")
  if [ -z "$base" ] || [ ! -f "$base" ]; then
    log "GAGAL $name: base.apk tidak ditemukan"
    return 1
  fi

  # Sumber mount harus bisa dibaca semua proses dan berlabel apk_data_file,
  # kalau tidak aplikasi gagal membukanya.
  chown 0:0 "$apk" 2>/dev/null
  chmod 0644 "$apk" 2>/dev/null
  chcon u:object_r:apk_data_file:s0 "$apk" 2>/dev/null

  unmount_pkg "$pkg"
  am force-stop "$pkg" 2>/dev/null
  if gns mount -o bind "$apk" "$base"; then
    am force-stop "$pkg" 2>/dev/null
    if gns grep -qF " $base " /proc/self/mountinfo 2>/dev/null; then
      log "OK    $name  <-  $(basename "$apk")"
    else
      log "OK?   $name di-mount, tapi tidak terlihat di namespace global"
    fi
    return 0
  fi
  log "GAGAL mount $name (<- $(basename "$apk"))"
  return 1
}

pkg_of() {
  case "$(basename "$1")" in
    "$PKG_YTM.apk" | *[Mm]usic*) echo "$PKG_YTM" ;;
    "$PKG_YT.apk" | *[Yy]ou[Tt]ube*) echo "$PKG_YT" ;;
  esac
}

# Mount semua APK Morphe di $MORPHE_DIR.
mount_all() {
  mkdir -p "$MORPHE_DIR"
  found=0
  for apk in "$MORPHE_DIR"/*.apk; do
    [ -f "$apk" ] || continue
    found=1
    pkg=$(pkg_of "$apk")
    if [ -n "$pkg" ]; then
      mount_one "$apk" "$pkg"
    else
      log "nama tak dikenal: $(basename "$apk") (pakai $PKG_YT.apk / $PKG_YTM.apk)"
    fi
  done
  [ "$found" = 0 ] && log "tidak ada berkas .apk di $MORPHE_DIR"
  return 0
}

# Lepas semua mount (dipakai saat modul dihapus).
unmount_all() {
  for pkg in "$PKG_YT" "$PKG_YTM"; do
    unmount_pkg "$pkg"
    am force-stop "$pkg" 2>/dev/null
  done
}
