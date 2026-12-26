#!/usr/bin/env bash
# Faltet einen angeschlossenen Pixel-Fold-Emulator im laufenden Spiel und prüft Layout und Spielstand.
# Aufruf: falttest.sh <app-debug.apk> <Ausgabeordner>
set -eEuo pipefail
apk=$1
out=$2
pkg=app.abyssalcommand
mkdir -p "$out"
exec 3>&2 # Protokoll des Laufs, auch wenn ein Aufruf seine Fehlerausgabe umleitet

# Jeder Aufruf hat eine Frist. Hängt einer, steht im Protokoll welcher, und wie es Gerät und App ging.
adb() {
  local rc=0
  timeout -k 5 45 adb "$@" || rc=$?
  if [ $rc -eq 124 ] || [ $rc -eq 137 ]; then
    echo "HÄNGT nach 45 s: adb $*" >&3
    diagnose
  elif [ $rc -ne 0 ]; then
    echo "Fehlercode $rc: adb $*" >&3
  fi
  return $rc
}
diagnose() {
  local q="timeout -k 2 15 adb"
  {
    echo "--- Zustand"
    $q get-state
    $q shell "getprop sys.boot_completed; cmd device_state print-state; ps -A -o PID,S,PCPU,NAME | grep -E 'abyssal|surfaceflinger|system_server|composer'"
    $q shell dumpsys window displays | grep -E 'init=|mCurrentFocus|mRotation='
    echo "--- Falz im Spiel"
    $q logcat -d -v time -s AbyssalDeck | tail -40
    $q shell dumpsys device_state | head -40
    $q shell "cmd overlay lookup $pkg android:string/config_display_features"
    echo "--- Protokoll des Geräts"
    $q logcat -d -t 3000 | grep -E "ANR|FATAL|Watchdog|SurfaceFlinger|DeviceState|goldfish|HWC" | grep -v PackageWatchdog | tail -80
  } >&3 2>&1 || true
}
trap 'echo "ABBRUCH in Zeile $LINENO: $BASH_COMMAND" >&3' ERR
step() { echo "[$(date +%T)] $*"; }
trap 'timeout 15 adb logcat -d > "$out/logcat.txt" 2>/dev/null || true' EXIT

fail() {
  echo "FEHLER: $*" >&2
  grep -o 'text="[^"][^"]*"' "$out/ui.xml" >&2 2>/dev/null || true
  diagnose
  adb exec-out screencap -p > "$out/fehler.png" || true
  exit 1
}
shot() { adb exec-out screencap -p > "$out/$1.png"; }

# Liest die Oberfläche. Nur im Pausenmenü steht das Bild still genug für uiautomator.
dump() {
  for _ in 1 2 3 4 5; do
    adb shell rm -f /sdcard/ui.xml # sonst zählte nach einem Fehlschlag der alte Stand
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    if adb exec-out cat /sdcard/ui.xml > "$out/ui.xml" 2>/dev/null && grep -q "$pkg" "$out/ui.xml"; then return 0; fi
    sleep 2
  done
  fail "Oberfläche nicht lesbar"
}
has() { grep -q "text=\"[^\"]*$1" "$out/ui.xml"; }
tap() {
  local b
  b=$(grep -o "text=\"$1\"[^>]*bounds=\"[^\"]*\"" "$out/ui.xml" | head -1 | grep -o '\[[0-9,]*\]\[[0-9,]*\]' | tr -c '0-9\n' ' ')
  [ -n "$b" ] || fail "Knopf «$1» fehlt"
  read -r l t r u <<< "$b"
  adb shell input tap $(((l + r) / 2)) $(((t + u) / 2))
}
# Restdistanz zur Station; sinkt sie nie zurück auf 1000, läuft derselbe Einsatz weiter.
remaining() { grep -o 'noch [0-9]* m bis' "$out/ui.xml" | grep -o '[0-9]*'; }

states=$(adb shell cmd device_state print-states)
echo "$states"
state() { echo "$states" | grep "name='$1'" | grep -o 'identifier=[0-9]*' | head -1 | cut -d= -f2; }
closed=$(state CLOSED); half=$(state HALF_OPENED); open=$(state OPENED)
[ -n "$closed" ] && [ -n "$half" ] && [ -n "$open" ] || fail "Emulator kennt die Faltzustände nicht"

adb shell settings put global policy_control "immersive.full=*" || true
adb shell settings put secure immersive_mode_confirmations confirmed
# Meldungen fremder Apps («Launcher reagiert nicht») lägen sonst über dem Spiel.
# Hängt oder stürzt das Spiel selbst, findet es die Suche im Protokoll am Schluss.
adb shell settings put global hide_error_dialogs 1
adb shell cmd device_state state "$open"
adb shell wm user-rotation lock 0 || true

adb install -r "$apk"
# Der Emulator schaltet die Beschreibung der Falz erst nach dem Hochfahren ein. Android liest sie pro
# App-Prozess nur einmal: Ein zu früh gestartetes Spiel sähe bis zu seinem Ende gar keine Falz.
overlay=com.android.internal.emulation.pixel_fold
hinge() { adb shell cmd overlay lookup $pkg android:string/config_display_features | tr -d '\r'; }
echo "Falz beim Teststart: «$(hinge)»"
adb shell cmd overlay enable-exclusive --user current --category $overlay
for _ in $(seq 20); do
  [[ $(hinge) == fold-* ]] && break
  sleep 1
done
echo "Falz vor dem Spielstart: «$(hinge)»"
[[ $(hinge) == fold-* ]] || fail "Emulator meldet keine Falz"
adb shell am force-stop "$pkg"

adb logcat -c
adb shell am start -W -n "$pkg/app.abyssal.MainActivity"
sleep 6
dump
tap "Einsatz starten"
sleep 4
pid=$(adb shell pidof "$pkg")
last=1000

check() { # <Name> <erwartetes Layout>
  step "prüfe $1"
  sleep 4
  shot "$1"
  adb shell input keyevent BACK
  sleep 2
  dump
  cp "$out/ui.xml" "$out/$1.xml"
  has "Weiter" || fail "$1: Pausenmenü fehlt"
  has "aktiv: $2" || fail "$1: Layout «$2» nicht aktiv"
  [ "$(adb shell pidof "$pkg")" = "$pid" ] || fail "$1: App wurde neu gestartet"
  local rest
  rest=$(remaining)
  [ "$rest" -le "$last" ] || fail "$1: Spielstand zurückgesetzt ($last m → $rest m)"
  last=$rest
  echo "OK $1: Layout $2, noch $rest m"
  tap "Weiter"
}

check aufgeklappt Aufgeklappt
adb shell cmd device_state state "$closed"
sleep 2
adb shell input keyevent WAKEUP
adb shell wm dismiss-keyguard
check aussendisplay Aussendisplay
adb shell cmd device_state state "$open"
check wieder-aufgeklappt Aufgeklappt

# Tabletop: halb geöffnet und so gedreht, dass die Falz waagrecht liegt.
# Mehrmals, weil genau dieser Wechsel aus Falten und Drehen am empfindlichsten ist.
for round in 1 2 3; do
  step "halb öffnen, Runde $round"
  adb shell cmd device_state state "$half"
  for rotation in 1 0 1; do
    step "drehen auf $rotation"
    adb shell wm user-rotation lock $rotation
    sleep 3
    shot "halb-offen-$round-$rotation"
  done
  check "tabletop-$round" Tabletop
  adb shell cmd device_state state "$open"
  check "flach-$round" Aufgeklappt
done

if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $pkg"; then fail "Absturz im Protokoll"; fi
adb logcat -d -v time -s AbyssalDeck
echo "Falttest bestanden."
