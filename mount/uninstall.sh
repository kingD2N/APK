#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Dijalankan saat modul dihapus: lepas mount dan hapus /data/adb/morphe.
# Aplikasi stok YouTube / YouTube Music tetap terpasang seperti biasa.
MODDIR=${0%/*}
. "$MODDIR/mountlib.sh"
. "$MODDIR/detachlib.sh"
unmount_all
# Kembalikan YouTube & YouTube Music ke Play Store.
reattach_apps "$MODDIR"
rm -rf "$MORPHE_DIR"
