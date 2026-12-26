#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 kingD2N
# SPDX-License-Identifier: Apache-2.0
#
# Magisk: Play Store keluar dari DenyList, supaya pustaka zygisk-detach dimuat di sana.
MODDIR=${0%/*}
[ -d "$MODDIR/zygisk" ] || exit 0
if magisk --denylist status >/dev/null 2>&1; then
  magisk --denylist rm com.android.vending >/dev/null 2>&1
fi
