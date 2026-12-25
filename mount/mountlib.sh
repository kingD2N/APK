#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Mount APK Morphe (YouTube / YouTube Music) di atas aplikasi stok yang sudah
# terpasang resmi dari Play Store.
#
# Aplikasi stok dipasang normal, jadi tanda tangan Google-nya yang tercatat di
# sistem. APK Morphe hanya di-mount di atasnya saat berjalan: tanda tangan tidak
# diperiksa ulang saat runtime, jadi login Google tetap jalan TANPA MicroG dan
# TANPA mematikan verifikasi tanda tangan (CorePatch / Patch Inti N).
#
# Taruh APK di /data/adb/morphe/. Nama berkas menentukan aplikasinya:
#   mengandung "Music"   -> com.google.android.apps.youtube.music
#   mengandung "YouTube" -> com.google.android.youtube

MORPHE_DIR=/data/adb/morphe
LOG=$MORPHE_DIR/mount.log

log() { echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG" 2>/dev/null; }

# Mount satu APK ($1) di atas base.apk milik paket ($2).
mount_one() {
  apk=$1
  pkg=$2
  [ -f "$apk" ] || return 1
  base=$(pm path "$pkg" 2>/dev/null | grep -m1 'base\.apk' | sed 's/^package://')
  if [ -z "$base" ] || [ ! -f "$base" ]; then
    log "lewati $pkg: aplikasi stok belum terpasang (pasang dulu dari Play Store)"
    return 1
  fi
  # APK harus dapat dibaca semua proses dan berlabel apk_data_file, kalau tidak
  # zygote menolak membukanya saat mount.
  chown 0:0 "$apk" 2>/dev/null
  chmod 0644 "$apk" 2>/dev/null
  chcon u:object_r:apk_data_file:s0 "$apk" 2>/dev/null
  # Lepas mount lama (kalau ada) lalu mount ulang; aplikasi dihentikan dulu supaya
  # proses berikutnya dibuka dari APK yang baru.
  umount -l "$base" 2>/dev/null
  am force-stop "$pkg" 2>/dev/null
  if mount -o bind "$apk" "$base"; then
    log "OK    $pkg  <-  $(basename "$apk")"
    return 0
  fi
  log "GAGAL mount $pkg  (<- $(basename "$apk"))"
  return 1
}

# Mount semua APK di $MORPHE_DIR, dipetakan ke paketnya lewat nama berkas.
mount_all() {
  mkdir -p "$MORPHE_DIR"
  found=0
  for apk in "$MORPHE_DIR"/*.apk; do
    [ -f "$apk" ] || continue
    found=1
    case "$(basename "$apk")" in
      com.google.android.apps.youtube.music.apk | *[Mm]usic*)
        mount_one "$apk" com.google.android.apps.youtube.music ;;
      com.google.android.youtube.apk | *[Yy]ou[Tt]ube* | *[Yy]outube*)
        mount_one "$apk" com.google.android.youtube ;;
      *)
        log "nama tak dikenal: $(basename "$apk") (harus mengandung 'YouTube' atau 'YouTube Music')" ;;
    esac
  done
  [ "$found" = 0 ] && log "tidak ada berkas .apk di $MORPHE_DIR"
  return 0
}
