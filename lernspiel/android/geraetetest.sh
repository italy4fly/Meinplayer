#!/usr/bin/env bash
# Installiert die App auf dem laufenden Emulator, stellt ihn auf die Bildschirmgrösse des
# Nokia T10 und lässt die App alle Spiele selbst durchspielen.
# Aufruf: geraetetest.sh <apk> <Ausgabeordner>
set -u
APK=$1
OUT=${2:-geraetetest}
mkdir -p "$OUT"

# Kein adb-Aufruf darf den Test aufhalten: Jeder bekommt eine Frist.
a() { timeout 60 adb "$@"; }

a shell wm size 800x1280
a shell wm density 213
timeout 180 adb install -r "$APK" || exit 1
a logcat -c
a shell am start -W -n app.sternenreise/.MainActivity --ez selftest true

line=""
for _ in $(seq 1 100); do
  line=$(timeout 20 adb logcat -d -s Sternenreise:I 2>/dev/null | grep -m1 "SELFTEST " || true)
  [ -n "$line" ] && break
  sleep 3
done

timeout 30 adb exec-out screencap -p > "$OUT/startseite.png"
timeout 30 adb logcat -d -s Sternenreise > "$OUT/logcat.txt"
timeout 30 adb logcat -d -s AndroidRuntime:E chromium:E ActivityManager:E > "$OUT/fehler.txt"
echo "${line:-Kein Ergebnis vom Selbsttest}"

case "$line" in
  *"SELFTEST OK"*) exit 0 ;;
esac
echo "--- Meldungen der App ---"; tail -n 40 "$OUT/logcat.txt"
echo "--- Fehler des Systems ---"; tail -n 40 "$OUT/fehler.txt"
exit 1
