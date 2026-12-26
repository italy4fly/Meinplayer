#!/usr/bin/env bash
# Faltet einen angeschlossenen Pixel-Fold-Emulator im laufenden Spiel und prüft Layout und Spielstand.
# Aufruf: falttest.sh <app-debug.apk> <Ausgabeordner>
set -euo pipefail
apk=$1
out=$2
pkg=app.abyssalcommand
mkdir -p "$out"
trap 'adb logcat -d > "$out/logcat.txt" 2>/dev/null || true' EXIT

fail() { echo "FEHLER: $*" >&2; adb exec-out screencap -p > "$out/fehler.png" || true; exit 1; }
shot() { adb exec-out screencap -p > "$out/$1.png"; }

# Liest die Oberfläche. Nur im Pausenmenü steht das Bild still genug für uiautomator.
dump() {
  for _ in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    if adb exec-out cat /sdcard/ui.xml > "$out/ui.xml" 2>/dev/null && grep -q "$pkg" "$out/ui.xml"; then return 0; fi
    sleep 2
  done
  fail "Oberfläche nicht lesbar"
}
has() { grep -q "text=\"$1\"" "$out/ui.xml"; }
tap() {
  local b
  b=$(grep -o "text=\"$1\"[^>]*bounds=\"[^\"]*\"" "$out/ui.xml" | head -1 | grep -o '\[[0-9,]*\]\[[0-9,]*\]' | tr -c '0-9\n' ' ')
  [ -n "$b" ] || fail "Knopf «$1» fehlt"
  read -r l t r u <<< "$b"
  adb shell input tap $(((l + r) / 2)) $(((t + u) / 2))
}
# Restdistanz zur Station; sinkt sie nie zurück auf 1000, läuft derselbe Einsatz weiter.
remaining() { grep -o 'text="[0-9]* m"' "$out/ui.xml" | grep -o '[0-9]*' | sort -n | tail -1; }

states=$(adb shell cmd device_state print-states)
echo "$states"
state() { echo "$states" | grep "name='$1'" | grep -o 'identifier=[0-9]*' | head -1 | cut -d= -f2; }
closed=$(state CLOSED); half=$(state HALF_OPENED); open=$(state OPENED)
[ -n "$closed" ] && [ -n "$half" ] && [ -n "$open" ] || fail "Emulator kennt die Faltzustände nicht"

adb shell settings put global policy_control "immersive.full=*" || true
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell cmd device_state state "$open"
adb shell wm user-rotation lock 0 || true
adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$pkg/app.abyssal.MainActivity"
sleep 6
dump
tap "Einsatz starten"
sleep 4
pid=$(adb shell pidof "$pkg")
last=1000

check() { # <Name> <muss sichtbar sein> <darf nicht sichtbar sein>
  sleep 4
  shot "$1"
  adb shell input keyevent BACK
  sleep 2
  dump
  cp "$out/ui.xml" "$out/$1.xml"
  has "Weiter" || fail "$1: Pausenmenü fehlt"
  has "$2" || fail "$1: «$2» fehlt"
  if [ -n "$3" ] && has "$3"; then fail "$1: «$3» gehört nicht in dieses Layout"; fi
  [ "$(adb shell pidof "$pkg")" = "$pid" ] || fail "$1: App wurde neu gestartet"
  local rest
  rest=$(remaining)
  [ "$rest" -le "$last" ] || fail "$1: Spielstand zurückgesetzt ($last m → $rest m)"
  last=$rest
  tap "Weiter"
}

check aufgeklappt "Sektorkarte" "Brücken-Check-in"
adb shell cmd device_state state "$closed"
sleep 2
adb shell input keyevent WAKEUP
adb shell wm dismiss-keyguard
check aussendisplay "Brücken-Check-in" "Sektorkarte"
adb shell cmd device_state state "$open"
check wieder-aufgeklappt "Sektorkarte" "Brücken-Check-in"

# Tabletop: halb geöffnet und so gedreht, dass die Falz waagrecht liegt.
adb shell cmd device_state state "$half"
for rotation in 1 0; do
  adb shell wm user-rotation lock $rotation
  sleep 4
  shot "halb-offen-$rotation"
done
adb shell wm user-rotation lock 1
check tabletop "Layout (Test)" "Sektorkarte"
adb shell cmd device_state state "$open"
check zum-schluss "Sektorkarte" "Brücken-Check-in"

if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $pkg"; then fail "Absturz im Protokoll"; fi
echo "Falttest bestanden."
