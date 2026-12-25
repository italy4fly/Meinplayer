#!/bin/bash
# Erzeugt Testvideos, startet den simulierten Anbieter und bedient die App. Erwartet einen laufenden Emulator.
set -e
here=$(dirname "$0"); media=$(mktemp -d)
bild="-f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=440:r=48000 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 50 -b:v 400k -ac 2"
ffmpeg -v error $bild -c:a mp2 -t 150 "$media/live.ts" & ffmpeg -v error $bild -c:a ac3 -t 300 "$media/movie.mkv" & wait
python3 -u "$here/server.py" "$media" > "$media/server.log" 2>&1 & server=$!
trap 'kill $server; adb logcat -d -s AndroidRuntime:E ExoPlayerImplInternal:E MeinPlayer:V | tail -60; tail -30 "$media/server.log"' EXIT
if [ "$3" = test_fernbedienung.py ]; then
  python3 -m venv "$media/venv"; "$media/venv/bin/pip" install -q androidtvremote2==0.3.3 websockets==17.4
  "$media/venv/bin/python" -u "$here/fernseher.py" "$media/fernseher.log" "$media" & fernseher=$!
  trap 'kill $server $fernseher; adb logcat -d -s AndroidRuntime:E MeinPlayer:V | tail -60; cat "$media/fernseher.log"' EXIT
fi
sleep 1
python3 -u "$here/${3:-test.py}" "$1" "$2" "$media/server.log"
