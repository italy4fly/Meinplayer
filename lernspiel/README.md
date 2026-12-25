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

## Gerätetest

`android/geraetetest.sh <apk> <Ausgabeordner>` installiert die App auf einem laufenden Emulator
oder angeschlossenen Tablet und lässt sie alle Spiele auf allen Stufen einmal selbst durchspielen.
Der Spielstand bleibt dabei unberührt.

## Schriften

Andika und Baloo 2, beide unter der SIL Open Font License (Lizenztexte in `android/app/src/main/assets/fonts`).
