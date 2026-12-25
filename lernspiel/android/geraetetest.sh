#!/usr/bin/env bash
# Installiert die App auf dem laufenden Emulator oder angeschlossenen Tablet und lässt sie
# alle Spiele selbst durchspielen. Ein Emulator wird dafür auf die Bildschirmgrösse des
# Nokia T10 gestellt; an einem echten Tablet wird nichts verstellt.
# Aufruf: geraetetest.sh <apk> <Ausgabeordner>
set -u
APK=$1
OUT=${2:-geraetetest}
mkdir -p "$OUT"

# Kein adb-Aufruf darf den Test aufhalten: Jeder bekommt eine Frist.
a() { timeout 60 adb "$@"; }

aufraeumen() {
  [ -n "${MITSCHNITT:-}" ] && kill "$MITSCHNITT" 2>/dev/null
  case "${GERAET:-}" in emulator-*)
    timeout 20 adb shell wm size reset
    timeout 20 adb shell wm density reset ;;
  esac
}
trap aufraeumen EXIT

GERAET=$(timeout 10 adb get-serialno 2>/dev/null)
case "$GERAET" in emulator-*)
  a shell wm size 800x1280
  a shell wm density "${DENSITY:-213}" ;;
esac

timeout 180 adb install -r "$APK" || exit 1
a logcat -c
adb logcat -v time > "$OUT/logcat-alles.txt" 2>/dev/null &
MITSCHNITT=$!
a shell am start -W -n app.sternenreise/.MainActivity --ez selftest true

line=""
ende=$((SECONDS + 300))
while [ $SECONDS -lt $ende ]; do
  line=$(grep -a -m1 "Sternenreise.*SELFTEST " "$OUT/logcat-alles.txt" || true)
  [ -n "$line" ] && break
  [ "$(timeout 10 adb get-state 2>/dev/null)" = device ] || { echo "Gerät nicht mehr erreichbar"; break; }
  sleep 3
done

timeout 30 adb exec-out screencap -p > "$OUT/startseite.png"
echo "${line:-Kein Ergebnis vom Selbsttest}"

case "$line" in
  *"SELFTEST OK"*) exit 0 ;;
esac
echo "--- Meldungen der App und Fehler des Systems ---"
grep -a "Sternenreise\|AndroidRuntime\|chromium\|ANR in\|FATAL" "$OUT/logcat-alles.txt" | tail -n 60
exit 1
