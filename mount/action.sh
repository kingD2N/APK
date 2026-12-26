#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Tombol "Action" di KernelSU/Magisk: cek versi stok dan mount ulang tanpa reboot.
MODDIR=${0%/*}
. "$MODDIR/mountlib.sh"

echo "Mount ulang APK Morphe dari $MORPHE_DIR ..."
: > "$LOG" 2>/dev/null
mount_all
echo ""
echo "Hasil:"
cat "$LOG" 2>/dev/null || echo "(tidak ada log)"
echo ""
for pkg in "$PKG_YT" "$PKG_YTM"; do
  b=$(base_path "$pkg")
  [ -n "$b" ] || continue
  if gns grep -qF " $b " /proc/self/mountinfo 2>/dev/null; then
    echo "$(app_name "$pkg"): ter-mount (Morphe aktif)"
  else
    echo "$(app_name "$pkg"): TIDAK ter-mount (versi stok)"
  fi
done
