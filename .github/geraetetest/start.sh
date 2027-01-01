#!/bin/bash
# Erzeugt Testvideos, startet den simulierten Anbieter und bedient die App. Erwartet einen laufenden Emulator.
set -e
here=$(dirname "$0"); media=$(mktemp -d)
bild="-f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=440:r=48000 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 50 -b:v 400k -ac 2"
ffmpeg -v error $bild -c:a mp2 -t 150 "$media/live.ts" & ffmpeg -v error $bild -c:a ac3 -t 300 "$media/movie.mkv" & ffmpeg -v error -f lavfi -i sine=330:r=44100 -b:a 128k -ac 2 -t 60 "$media/radio.mp3" & wait
# Nach dem Test schaltet der Ablauf den Emulator aus. Einmal sagte der nur „bye bye“ und blieb dann stehen, bis nach einer Stunde alles abgebrochen wurde, obwohl der Test längst bestanden war.
setsid bash -c "while kill -0 $$; do sleep 5; done; sleep 120; pkill -9 qemu-system" < /dev/null > /dev/null 2>&1 &
python3 -u "$here/server.py" "$media" > "$media/server.log" 2>&1 & server=$!
trap 'kill $server; sudo dmesg | grep -iE "oom|killed|segfault|qemu" | tail -5; timeout 60 adb logcat -d -b crash | cut -c1-300 | grep -B2 -A12 -E "FATAL|Caused by" | head -60; timeout 60 adb logcat -d -s AndroidRuntime:E ExoPlayerImplInternal:E MeinPlayer:V | tail -60; tail -30 "$media/server.log"' EXIT
if [ "$3" = test_fernbedienung.py ] || [ "$ART" = fernbedienung ]; then
  python3 -m venv "$media/venv"; "$media/venv/bin/pip" install -q androidtvremote2==0.3.3 websockets==17.4
  # Google Home gibt es auf dem Emulator nicht: eine leere App mit demselben Paketnamen
  sdk=${ANDROID_HOME:-$ANDROID_SDK_ROOT}; tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1); platform=$(ls -d "$sdk"/platforms/android-3[0-9]/ | sort -V | tail -1)
  cat > "$media/AndroidManifest.xml" <<'X'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.google.android.apps.chromecast.app">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33" />
    <application android:hasCode="false" android:label="Google Home">
        <activity android:name="android.app.Activity" android:exported="true">
            <intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>
        </activity>
    </application>
</manifest>
X
  "$tools/aapt2" link --manifest "$media/AndroidManifest.xml" -I "$platform/android.jar" -o "$media/unsigned.apk"
  "$tools/zipalign" 4 "$media/unsigned.apk" "$media/google-home.apk"
  keytool -genkeypair -keystore "$media/k.p12" -storepass testtest -alias t -keyalg RSA -dname CN=Test 2>/dev/null
  "$tools/apksigner" sign --ks "$media/k.p12" --ks-pass pass:testtest "$media/google-home.apk"
  "$media/venv/bin/python" -u "$here/fernseher.py" "$media/fernseher.log" "$media" & fernseher=$!
  trap 'kill $server $fernseher; timeout 60 adb logcat -d -s AndroidRuntime:E MeinPlayer:V | tail -60; cat "$media/fernseher.log"' EXIT
fi
sleep 1
python3 -u "$here/${3:-test.py}" "$1" "$2" "$media/server.log"
