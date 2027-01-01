# MeinPlayer

*Powered by Mascaro Intelligence*

IPTV-App für Android und Windows: Live-TV, Filme und Serien vom eigenen Xtream-Codes-Zugang – nur deutsche Inhalte, mit Übertragung auf Chromecast und Google TV.

## Installieren

1. `MeinPlayer_Mobile_v4.9.apk` auf dem Handy oder Tablet öffnen (für den Pixel Fold gibt es `MeinPlayer_Fold_v4.9.apk`) und „Aus dieser Quelle installieren“ erlauben (Android 8 oder neuer).
2. Die Nachricht des Anbieters mit Benutzername, Passwort und Server kopieren.
3. In der App auf **Einfügen und anmelden** tippen. Fertig.

Zugangsdaten werden nur verschlüsselt auf dem Gerät gespeichert und nur auf ausdrücklichen Wunsch verschlüsselt an die eigenen Geräte im WLAN weitergegeben. Sie gehören nie in dieses öffentliche Repository oder in eine gebaute APK.

## Fernbedienung für ein eigenes Gerät

`MeinPlayer_Fernbedienung_v4.9.apk` ist eine zweite App für ein altes Handy, das nur noch die Fernbedienung sein soll (z. B. ein Pixel 4). Beide Apps können nebeneinander installiert sein.

1. Installieren und einmal mit den Zugangsdaten anmelden.
2. Den Fernseher auswählen. Er bleibt gemerkt und lässt sich oben jederzeit wechseln.
3. **Lautstärke und Ausschalten** – Google Cast kann beides an vielen Fernsehern nicht. Darum spricht die App direkt mit dem Samsung-Fernseher (ab 2016, einmal am Fernseher „Zulassen“ wählen) oder mit Google TV (einmal einen Code eintippen).
4. **Als Startbildschirm festlegen** – danach erscheint die Fernbedienung von selbst, sobald das Gerät entsperrt oder eingeschaltet wird.
5. Tipp: Displaysperre auf „Keine“ stellen (Einstellungen der App → Displaysperre).

Alles, was man auswählt, startet sofort auf dem Fernseher; auf dem Gerät selbst läuft nie etwas. Es gibt Tasten für Lautstärke, Stumm, Sender auf/ab, letzten Sender und Sendernummern, dazu Favoriten, Weiterschauen, Spulen und den Schlummer-Timer. Bei Live-TV steht vor jedem Sender seine Nummer: Antippen schaltet ihn am Fernseher ein, das Uhr-Symbol zeigt sein Programm. Die Suche findet auch, was im Fernsehen läuft und kommt. Bei Tippfehlern schlägt sie vor, was gemeint sein könnte. Erinnerungen gibt es hier keine, denn das Gerät liegt meistens mit dunklem Bildschirm da. Verbunden wird erst beim Auswählen, nicht schon beim Entsperren – sonst würde der Fernseher jedes Mal angehen.

Ohne die Einrichtung in Schritt 3 gelten die Grenzen von Google Cast: Der Fernseher lässt sich nicht ausschalten, Lautstärke und Stumm wirken nur, solange etwas übertragen wird, und an vielen Fernsehern gar nicht. HDMI-Eingänge und andere Apps lassen sich nicht steuern.

**Zuhause:** Die Taste unten rechts öffnet Google Home (Licht, Heizung, Storen …). Zurück geht es mit einem Wisch vom unteren Rand nach oben, mit der Home-Taste oder von selbst, sobald der Bildschirm ausgeht. In Kinderprofilen fehlt die Taste.

**Zurück zum normalen Handy:** Profilbild → Einstellungen → Automatisch starten.

## Für den Fernseher (Google TV Streamer)

`MeinPlayer_TV_v4.9.apk` läuft direkt auf der Box: eigene Oberfläche fürs Steuerkreuz, kein Handy und kein Übertragen nötig.

1. Auf der Box: Einstellungen → System → Info → siebenmal auf **Android TV OS-Build** drücken. Das schaltet die Entwickleroptionen frei.
2. Die App **Send files to TV** auf Box und Handy installieren und die APK vom Handy an die Box schicken.
3. Auf der Box die Datei öffnen, „Unbekannte Apps installieren“ für diese App erlauben und installieren.
4. MeinPlayer öffnen, den QR-Code mit dem Handy scannen, die Nachricht des Anbieters einfügen. Fertig.

| Taste beim Fernsehen | Wirkung |
|---|---|
| ▲ ▼ | Sender umschalten |
| ◀ | Senderliste |
| OK oder ▶ | Bedienung: Favorit, letzter Sender, Qualität, Ton, Timer |
| Zahlen | direkt zum Sender (falls die Fernbedienung welche hat) |
| Zurück | schliessen |

Bei Filmen hält OK an, ◀ ▶ spult. In Listen öffnet langes Drücken von OK die Optionen. Profile und Favoriten lassen sich mit den anderen Geräten abgleichen (siehe unten).

## Im geparkten Auto (Android Auto)

`MeinPlayer_Auto_v4.9.apk` ist eine kleine zweite App fürs Handy. Sie zeigt Filme, Serien und Live-TV auf der Anzeige im Auto, aber nur, solange es steht: Beim Losfahren schliesst Android Auto die Seite, und zusätzlich sperrt die App selbst, sobald das GPS Tempo meldet. Sie braucht MeinPlayer auf demselben Handy (nicht auf der Fernbedienung), Android 15 oder neuer und beide APKs aus demselben Release.

1. Beide APKs installieren und in MeinPlayer angemeldet sein.
2. MeinPlayer Auto am Handy öffnen und der Anleitung folgen. In Android Auto müssen „Unbekannte Quellen“ erlaubt sein, weil die App nicht aus dem Play Store kommt.
3. Auto auf P stellen und MeinPlayer Auto auf der Anzeige im Auto öffnen.

Die App hat keine Berechtigung fürs Internet und kennt weder Zugang noch Adressen. Beides bleibt in MeinPlayer; von dort bekommt sie Listen, Bilder und das laufende Video. Auch Profile, Freigaben für Kinder und „Weiterschauen“ gelten von dort.

## Für den Windows-PC

`MeinPlayer-PC-3.2-Final-Installation.exe` installiert die App unter Windows 10 und 11 (64 Bit), ohne Administratorrechte. VLC steckt schon darin. 3.2 Final ist die letzte Version für Windows, sie wird nicht weiterentwickelt.

1. Datei öffnen. Windows warnt, weil die App nicht signiert ist: **Weitere Informationen → Trotzdem ausführen**.
2. Die Nachricht des Anbieters kopieren, MeinPlayer-PC öffnen, **Einfügen und anmelden**.

| Taste beim Schauen | Wirkung |
|---|---|
| Leertaste | Pause |
| F, F11 oder Doppelklick | Vollbild |
| ← → | Sender umschalten, bei Filmen 10 Sekunden spulen |
| ↑ ↓ oder Mausrad | Lautstärke, M = stumm |
| L | Senderliste |
| P | kleines Fenster über allen anderen |
| Esc | zurück; das Bild läuft klein weiter |

Strg+1 bis Strg+5 wechseln zwischen Start, Live-TV, Filmen, Serien und Suche. Profile und Favoriten lassen sich mit den anderen Geräten abgleichen (siehe unten). Übertragen auf den Fernseher kann die PC-App nicht. Falls etwas nicht läuft: Das Protokoll liegt in `%LOCALAPPDATA%\MeinPlayer\protokoll.txt` und enthält keine Zugangsdaten.

## Was die App kann

- **Nur Deutsch:** erkennt deutsche Kategorien und Sender an Kennungen wie `DE |`, `[DE]`, 🇩🇪, `GERMANY`, auch AT und CH. Einstellungen → Kategorien erlaubt Ausnahmen.
- **Ein Sender statt fünf:** `RTL HD`, `RTL FHD`, `RTL HEVC` … werden zu einem Eintrag mit Qualitätsauswahl; fällt eine Variante aus, springt die nächste ein.
- **Programm:** laufende und nächste Sendung, Programmübersicht (Uhr-Symbol neben dem Sender), Rückblick bei Sendern mit Archiv.
- **Startseite, die dich kennt:** ein großer Vorschlag, laufendes Programm deiner Sender und Filme, die zu dir passen – jeweils mit dem wahren Grund („Weil du … gesehen hast“). Alles wird auf dem Handy berechnet, nichts geht ins Netz.
- **Profile für die Familie:** eigener Verlauf, eigene Merkliste und eigene Vorschläge für bis zu sechs Personen (Kreis oben rechts).
- **Überall dieselben Profile:** Favoriten, Weiterschauen, Avatare, Freigaben und Eltern-PIN gleichen sich im WLAN von selbst zwischen Handy, Fernbedienung, Fernseher und PC ab. Einrichten: auf einem Gerät „Einstellungen“ → „Geräte abgleichen“ → „Code zeigen“, auf dem anderen „Code eingeben“. Ohne Cloud, von Gerät zu Gerät verschlüsselt.
- **Spielstände und Spielzeit auf allen Geräten:** Ab Version 4.8 auf jedem Gerät wandert auch mit, was Kinder in den Spielen gebaut haben, dazu Spielzeit, Radio-Einstellungen, zuletzt Gesuchtes und die Vibration. Die Spielzeit zählt auf allen Geräten zusammen. Wurde auf zwei Geräten getrennt gebaut, bleibt beides erhalten: Die Eltern wählen, womit es weitergeht, und holen das andere jederzeit zurück. Die Geräte müssen sich dafür im WLAN begegnen, also gleichzeitig offen sein. Die Fernbedienung gibt weiter, was Tablet und Fernseher einander verpasst haben, auch mit dunklem Bildschirm; am zuverlässigsten, wenn sie am Ladekabel hängt. Ist sie mit PIN oder Muster gesperrt, musst du sie nach einem Neustart zuerst einmal entsperren.
- **Mehrere Anbieterzugänge:** „Einstellungen“ → „Anbieterzugänge“ (nur für Erwachsene, hinter der Eltern-PIN). Ist ein Zugang belegt, nimmt die App von selbst den nächsten freien, auch beim Übertragen; Filme gehen an derselben Stelle weiter. Alle Zugänge müssen beim selben Anbieter sein. Auf Wunsch kennen alle verbundenen Geräte dieselben Zugänge, sobald überall Version 3.2 läuft.
- **Wer schaut gerade?** Handy, Tablet und Fold zeigen, was auf den eigenen Geräten ab Version 4.0 läuft. Erwachsene holen es nach einer Rückfrage herüber: Dort stoppt es, hier geht es an derselben Stelle weiter. Unter „Geräte abgleichen“ lässt sich ausschalten, dass andere den Titel sehen.
- **„Schaust du noch?“** gibt nach vier Stunden ohne Tastendruck den Zugang für andere frei; abschaltbar. Zwei Wochen bevor ein Zugang abläuft, steht das auf der Startseite.
- **Downloads (Handy, Tablet, Fold):** Filme und Folgen mit dem Pfeil laden und ohne Internet schauen. Geladen wird nur auf Wunsch über mobile Daten, und wer live schaut, hat immer Vorrang vor dem Laden. Kinder sehen nur, was für sie freigegeben ist.
- **Suche, die mitdenkt:** verzeiht Tippfehler, ergänzt beim Schreiben und findet auch nach Schauspielern, Genre, Sprache oder Stimmung. Nennt der Anbieter zu einem Film kein Genre, hilft ein eingebautes Verzeichnis mit rund 100 000 Filmen; was auch dort fehlt, sagt die Suche dazu. Dazu Filter, Sortierung und zusammengestellte Reihen. Schauspieler und Handlung sammelt die App nach und nach; am Anfang fehlen darum noch welche.
- **Spielen (Kinderprofile):** Klotzhafen, Heldenkino, Inselretter und die Würfelwelt zum freien Bauen auf Handy, Tablet, Fold und am Fernseher, die Sternenreise zum Lesen und Rechnen auf Handy, Tablet und Fold. Ohne Werbung, ohne Punkte, ohne Verlieren und ohne Internet, vorgelesen von einer eigenen Erzählerin. Die Eltern stellen die Spielzeit je Kind hinter der PIN ein: von 0 bis 240 Minuten am Tag oder uneingeschränkt. Ist die Zeit um, geben sie über „Für Eltern“ zehn Minuten mehr.
- **Kinderradio (Kinderprofile):** Mini Flux, Wolkenradio und Radio Pilatus, auch neben einem Spiel; dort wechselt ein Knopf den Sender; spricht das Spiel, wird das Radio leiser. Eltern schalten Sender je Kind ein oder aus.
- **Avatare:** Jedes Profil bekommt ein eigenes Gesicht: Mensch oder Tier, mit Frisur, Haar- und Hautfarbe, Ausdruck, Brille, Mütze und mehr.
- **Farben aus dem Cover:** Seite, Player und Fernbedienung nehmen die Farben des Films oder Senders an, Leisten und Fenster sind durchscheinend.
- **Flüssiges Glas**: Die Leiste schwebt über den Inhalten und bricht am Rand das Licht (ab Android 13), die Auswahl gleitet als Tropfen
- **Spürbare Tasten**: Lauter, leiser, Ein/Aus und die 5 fühlen sich verschieden an; in den Einstellungen abschaltbar
- **Kinderprofile:** Kinder sehen nur, was die Eltern freigegeben haben. Heraus geht es nur mit der Eltern-PIN, Sender laufen auf Wunsch nur von 6 bis 20 Uhr.
- **Programmübersicht:** Live-TV zeigt zu jedem Sender, was gerade läuft, worum es geht, wie lange noch und was danach kommt. Auf dem Handy schaltet ein Tipp ein, auf Tablets und aufgeklappt zeigt er rechts das Programm, und das Dreieck schaltet ein. Oben lässt sich auf das Abendprogramm um 20:15 umschalten (ab 22 Uhr das von morgen). Die Programmdaten kommen nicht vom Anbieter, sondern aus freien XMLTV-Quellen ([TV7_EPG_Data](https://github.com/mathewmeconry/TV7_EPG_Data), [Zattoo-EPG](https://github.com/Fellfresse/Zattoo-EPG)). Die App lädt sie im Hintergrund und ordnet sie auf dem Gerät den Sendern zu; nur was dort fehlt, fragt sie beim Anbieter nach.
- **Weiterschauen,** Favoriten, Suche über alles, nächste Folge automatisch, Schlummer-Timer, Bild im Bild, Ton- und Untertitelwahl.
- **Gesten im Player:** links wischen = Helligkeit, rechts = Lautstärke, doppelt tippen = 10 s spulen, waagrecht wischen = Sender wechseln.
- **Kleines Bild:** Zurück macht das Bild klein, statt es zu beenden: So lässt sich beim Schauen weiterstöbern. Das X beendet, ein Tipp macht wieder gross.
- **Erinnerungen:** Die Suche findet auch Sendungen im Fernsehen. Die Glocke daneben erinnert kurz vor Beginn, auch wenn die App geschlossen ist.
- **Am Fernseher:** Auch dort findet die Suche, was läuft und kommt, und unter jedem Film und jeder Serie steht „Mehr wie dieser“. Das Logo beim Öffnen läuft einmal am Tag ganz, sonst nur kurz.
- **Jugendschutz:** Erwachsenen-Inhalte sind ab Werk ausgeblendet.

## Übertragen auf Google-Geräte

Chromecasts spielen HLS nur mit CORS-Freigabe und rohes MPEG-TS gar nicht. Die App probiert deshalb automatisch mehrere Wege:

1. **Direkt** – das Gerät holt den Stream selbst, das Handy darf ausgehen.
2. **Über das Handy** – ein kleiner Server in der App reicht den Stream im WLAN weiter.
3. **Umverpackt** – die App zerlegt den TS-Strom live in HLS-Abschnitte (ohne Neukodierung).

Codecs, die das Gerät nicht kennt (z. B. HEVC auf älteren Chromecasts, AC-3-Ton), lassen sich so nicht ergänzen; auf dem Handy laufen sie.

## Entwickeln

```
./gradlew :core:test :app:testHandyDebugUnitTest :app:testTvDebugUnitTest   # Tests, Bildschirmfotos in app/build/outputs/roborazzi
./gradlew :app:assembleRelease :auto:assembleRelease   # alle fünf APKs
```

- `core/` – reines Kotlin: Xtream-Client, Deutsch-Filter, Sendergruppierung, Cast-Relay
- `app/` – Oberfläche (Compose), Wiedergabe (Media3/ExoPlayer), Google Cast
- `app/src/fernbedienung/` – was die Fernbedienung anders macht: Name, Symbol, Startbildschirm. Der Rest hängt an `Graph.remote`.
- `auto/` – MeinPlayer Auto, `draht/` die Schnittstelle zur Haupt-App, `app/src/auto/` deren Gegenstück
- `spiele/`, `klotzhafen/` – die Spiele der Kinder, `werkzeug/stimme/` die Aufnahmen der Erzählerin
- `gemeinsam/` – was Android und PC teilen: Profile, Abgleich, Spielbuch (Spielstände und Spielzeit), Teile der Oberfläche
- `werkzeug/filmverzeichnis/` – baut `filme.bin`, das Verzeichnis der Filmgenres
- `app/src/tv/` – Oberfläche für Google TV; Daten und Wiedergabe kommen aus `app/src/main/`.

GitHub Actions baut bei jedem Push. Ist das Secret `SIGNING_KEYSTORE` (Base64 eines PKCS12-Schlüssels, Alias und Passwort `meinplayer`) gesetzt, entsteht auf `main` zusätzlich ein Release mit gleichbleibender Signatur, das sich als Update installieren lässt.

## Lizenz

GPL-3.0, weil die App den [FFmpeg-Decoder von Jellyfin](https://github.com/jellyfin/jellyfin-androidx-media) enthält. Die PC-App liefert VLC (LGPL 2.1, Module GPL 2) und vlcj (GPL 3) mit; Hinweise und Texte liegen in `pc/lizenzen`. Das Verzeichnis der Filmgenres (`filme.bin`) stammt aus Daten von [Wikidata](https://www.wikidata.org), freigegeben unter [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/deed.de). Symbole: Material Icons, Apache 2.0. Name und Logo von Mascaro Intelligence (`brand_*.xml`, `ic_launcher_foreground.xml`, `vorspann`) sind davon ausgenommen.

`lernspiel/` ist ein eigenständiges Lernspiel und hat mit der App nichts zu tun.
