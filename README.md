# MeinPlayer

IPTV-App für Android: Live-TV, Filme und Serien vom eigenen Xtream-Codes-Zugang – nur deutsche Inhalte, mit Übertragung auf Chromecast und Google TV.

## Installieren

1. `MeinPlayer.apk` auf dem Handy öffnen und „Aus dieser Quelle installieren“ erlauben (Android 8 oder neuer).
2. Die Nachricht des Anbieters mit Benutzername, Passwort und Server kopieren.
3. In der App auf **Einfügen und anmelden** tippen. Fertig.

Zugangsdaten werden nur verschlüsselt auf dem Gerät gespeichert. Sie gehören nie in dieses öffentliche Repository oder in eine gebaute APK.

## Was die App kann

- **Nur Deutsch:** erkennt deutsche Kategorien und Sender an Kennungen wie `DE |`, `[DE]`, 🇩🇪, `GERMANY`, auch AT und CH. Einstellungen → Kategorien erlaubt Ausnahmen.
- **Ein Sender statt fünf:** `RTL HD`, `RTL FHD`, `RTL HEVC` … werden zu einem Eintrag mit Qualitätsauswahl; fällt eine Variante aus, springt die nächste ein.
- **Programm:** laufende und nächste Sendung, Programmübersicht (Uhr-Symbol neben dem Sender), Rückblick bei Sendern mit Archiv.
- **Startseite, die dich kennt:** ein großer Vorschlag, laufendes Programm deiner Sender und Filme, die zu dir passen – jeweils mit dem wahren Grund („Weil du … gesehen hast“). Alles wird auf dem Handy berechnet, nichts geht ins Netz.
- **Profile für die Familie:** eigener Verlauf, eigene Merkliste und eigene Vorschläge für bis zu sechs Personen (Kreis oben rechts).
- **Kinderprofile:** Kinder sehen nur, was die Eltern freigegeben haben. Heraus geht es nur mit der Eltern-PIN, Sender laufen auf Wunsch nur von 6 bis 20 Uhr.
- **Weiterschauen,** Favoriten, Suche über alles, nächste Folge automatisch, Schlummer-Timer, Bild im Bild, Ton- und Untertitelwahl.
- **Gesten im Player:** links wischen = Helligkeit, rechts = Lautstärke, doppelt tippen = 10 s spulen, waagrecht wischen = Sender wechseln.
- **Jugendschutz:** Erwachsenen-Inhalte sind ab Werk ausgeblendet.

## Übertragen auf Google-Geräte

Chromecasts spielen HLS nur mit CORS-Freigabe und rohes MPEG-TS gar nicht. Die App probiert deshalb automatisch mehrere Wege:

1. **Direkt** – das Gerät holt den Stream selbst, das Handy darf ausgehen.
2. **Über das Handy** – ein kleiner Server in der App reicht den Stream im WLAN weiter.
3. **Umverpackt** – die App zerlegt den TS-Strom live in HLS-Abschnitte (ohne Neukodierung).

Codecs, die das Gerät nicht kennt (z. B. HEVC auf älteren Chromecasts, AC-3-Ton), lassen sich so nicht ergänzen; auf dem Handy laufen sie.

## Entwickeln

```
./gradlew :core:test :app:testDebugUnitTest   # Tests, Bildschirmfotos in app/build/outputs/roborazzi
./gradlew :app:assembleRelease                # APK
```

- `core/` – reines Kotlin: Xtream-Client, Deutsch-Filter, Sendergruppierung, Cast-Relay
- `app/` – Oberfläche (Compose), Wiedergabe (Media3/ExoPlayer), Google Cast

GitHub Actions baut bei jedem Push. Ist das Secret `SIGNING_KEYSTORE` (Base64 eines PKCS12-Schlüssels, Alias und Passwort `meinplayer`) gesetzt, entsteht auf `main` zusätzlich ein Release mit gleichbleibender Signatur, das sich als Update installieren lässt.

## Lizenz

GPL-3.0, weil die App den [FFmpeg-Decoder von Jellyfin](https://github.com/jellyfin/jellyfin-androidx-media) enthält. Symbole: Material Icons, Apache 2.0.

`lernspiel/` ist ein eigenständiges Lernspiel und hat mit der App nichts zu tun.
