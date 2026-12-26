#!/usr/bin/env bash
#
# ¿Arranca el APK minificado? Lo instala en el emulador o móvil conectado por adb, lo abre y mira que siga vivo.
#
#   ./packaging/smoke-test-android.sh app/build/outputs/apk/release/app-release.apk
set -euo pipefail

APK="${1:?Uso: $0 <apk>}"
ID=app.vigroove.android

adb install -r "$APK"
adb logcat -c
adb shell monkey -p "$ID" -c android.intent.category.LAUNCHER 1 > /dev/null
sleep 25

if ! adb shell pidof "$ID" > /dev/null || adb logcat -d -b crash | grep -q "Process: $ID"; then
    echo "  ✗ la app se ha cerrado"
    adb logcat -d -b crash
    exit 1
fi
echo "  ✓ la app arranca y sigue abierta"
