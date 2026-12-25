#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Tombol "Action" di KernelSU: mount ulang tanpa reboot. Jalankan setelah
# mengganti APK di /data/adb/morphe (mis. setelah update dari notifier).
MODDIR=${0%/*}
. "$MODDIR/mountlib.sh"

echo "Mount ulang APK Morphe dari $MORPHE_DIR ..."
: > "$LOG" 2>/dev/null
mount_all
echo ""
echo "Selesai. Hasil:"
cat "$LOG" 2>/dev/null || echo "(tidak ada log)"
