#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Dijalankan otomatis tiap boot (late_start service). Menunggu sistem siap lalu
# mount semua APK Morphe di /data/adb/morphe di atas aplikasi stoknya.
MODDIR=${0%/*}
. "$MODDIR/mountlib.sh"

# Tunggu boot selesai (maks ~120 dtk) supaya pm & paket sudah siap.
i=0
while [ "$(getprop sys.boot_completed)" != 1 ] && [ "$i" -lt 60 ]; do
  sleep 2
  i=$((i + 1))
done
sleep 5

: > "$LOG" 2>/dev/null
log "boot: mulai mount Morphe"
mount_all
