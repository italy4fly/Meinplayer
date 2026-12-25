#!/usr/bin/env bash
# Installiert die App auf dem laufenden Emulator, stellt ihn auf die Bildschirmgrösse des
# Nokia T10 und lässt die App alle Spiele selbst durchspielen.
# Aufruf: geraetetest.sh <apk> <Ausgabeordner>
set -u
APK=$1
OUT=${2:-geraetetest}
mkdir -p "$OUT"

adb shell wm size 800x1280
adb shell wm density 213
adb install -r "$APK" || exit 1
adb logcat -c
adb shell am start -W -n app.sternenreise/.MainActivity --ez selftest true

line=""
for _ in $(seq 1 120); do
  line=$(adb logcat -d -s Sternenreise:I | grep -m1 "SELFTEST " || true)
  [ -n "$line" ] && break
  sleep 2
done

adb exec-out screencap -p > "$OUT/startseite.png"
adb logcat -d -s Sternenreise > "$OUT/logcat.txt"
adb logcat -d -s AndroidRuntime:E chromium:E > "$OUT/fehler.txt"
echo "${line:-Kein Ergebnis vom Selbsttest}"

case "$line" in
  *"SELFTEST OK"*) exit 0 ;;
  *) exit 1 ;;
esac
