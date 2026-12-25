# Sternenreise

Ein ruhiges Lernspiel zum Lesen und Rechnen lernen: acht kurze Spiele mit drei Stufen,
Vorlesestimme, Stickern, Tagesplan und Elternbereich.

- `index.html` ist das ganze Spiel. Die Datei läuft in jedem Browser.
- `android/` macht daraus eine App für Android-Tablets (abgestimmt auf das Nokia T10, 8 Zoll, 1280 x 800).

## Was die App zusätzlich kann

- Vollbild im Querformat, der Bildschirm bleibt an
- Vorlesen mit der Stimme des Tablets, auch ohne Internet
- Schriften und Spielstand liegen in der App; die App hat keine Berechtigungen und keinen Netzzugriff
- Die Zurück-Taste führt zur Startseite, nicht aus der App
- Im Elternbereich lässt sich die App fixieren, damit das Tablet in der App bleibt

## Bauen

```
cd lernspiel/android
./gradlew assembleRelease
```

Die fertige Datei liegt danach unter `app/build/outputs/apk/release/app-release.apk`.
Braucht JDK 17 oder neuer und das Android SDK (`ANDROID_HOME`).

## Signatur

Android ersetzt eine installierte App nur durch eine neuere, wenn beide mit demselben Schlüssel
signiert sind. Ohne eigenen Schlüssel signiert der Bau mit einem Wegwerf-Schlüssel: Für ein Update
muss die App dann zuerst deinstalliert werden, und der Spielstand geht verloren.

Einmalig einen eigenen Schlüssel anlegen und gut aufbewahren (nie ins Repository legen):

```
keytool -genkeypair -storetype PKCS12 -keystore release.p12 -alias meinplayer \
  -storepass meinplayer -keypass meinplayer -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Sternenreise"
```

- Lokal: `SIGNING_KEYSTORE_FILE=/pfad/zu/release.p12 ./gradlew assembleRelease`
- Auf GitHub: die Ausgabe von `base64 -w0 release.p12` als Actions-Secret `SIGNING_KEYSTORE` speichern.
  Dann signiert der Workflow jede APK gleich und veröffentlicht sie auf `main` als Release.

## Gerätetest

`android/geraetetest.sh <apk> <Ausgabeordner>` installiert die App auf einem laufenden Emulator
oder angeschlossenen Tablet und lässt sie alle Spiele auf allen Stufen einmal selbst durchspielen.
Nur ein Emulator wird dafür auf die Bildschirmgrösse des Nokia T10 umgestellt.
Der Spielstand bleibt dabei unberührt.

## Schriften

Andika und Baloo 2, beide unter der SIL Open Font License (Lizenztexte in `android/app/src/main/assets/fonts`).
