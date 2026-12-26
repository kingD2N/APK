#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Dijalankan otomatis tiap boot (late_start service). Menunggu sistem siap, memasang
# stok versi yang cocok bila perlu, lalu mount APK Morphe di atasnya.
MODDIR=${0%/*}
. "$MODDIR/mountlib.sh"

# Tunggu boot selesai dan package manager siap (maks ~3 menit).
i=0
while [ "$i" -lt 90 ]; do
  if [ "$(getprop sys.boot_completed)" = 1 ] && pm path android >/dev/null 2>&1; then
    break
  fi
  sleep 2
  i=$((i + 1))
done
sleep 5

: > "$LOG" 2>/dev/null
log "boot: mulai mount Morphe"
mount_all
