# Abyssal Command

Taktisches Tiefsee-Spiel für Foldables, ausgelegt auf das Google Pixel 11 Pro Fold (Android 17).
Kotlin, Jetpack Compose, Compose Canvas. Alle Grafiken und Klänge entstehen im Code.

## Bauen

Voraussetzungen: JDK 17 oder neuer und das Android SDK. Android Studio lädt Plattform 37.2 beim ersten Öffnen nach.

```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # auf ein angeschlossenes Gerät
./gradlew testDebugUnitTest      # Spiellogik und Layouts; Bilder unter app/build/screenshots
```

Der Workflow «Abyssal Command bauen» legt die fertige APK als Artefakt `AbyssalCommand-debug` ab.

## Layouts

| Haltung | Erkennung | Inhalt |
|---|---|---|
| Tabletop | `HALF_OPENED`, waagrechte Falz | Sicht oben, Rahmen über der Falz, Kommandopult unten |
| Aufgeklappt | Fenster ab 600 × 480 dp | Sicht, Steuerung, Sektorkarte, Logbuch, Ausbau |
| Aussendisplay | kleineres Fenster | Brücken-Check-in mit Autopilot und drei Entscheidungen |

Die Falz des Pixel Fold verläuft im Hochformat senkrecht. Für den Tabletop-Modus das halb geöffnete Gerät
quer auf den Tisch stellen. Senkrecht halb geöffnet liegt die Spaltengrenze des Aufgeklappt-Layouts auf der Falz.

Ohne Faltgerät: Pause, dann «Layout (Test)».

Damit das Spiel beim Zuklappen auf dem Aussendisplay weiterläuft, muss das Gerät das zulassen:
Einstellungen, Display, «Apps beim Zuklappen weiter verwenden». Sonst sperrt Android den Bildschirm.
Der Spielstand bleibt auch dann erhalten.

## Spielregeln

- **Energie:** 10 Einheiten für Antrieb (Tempo), Sonar (Reichweite, Scan-Tempo) und Hülle (weniger Schaden).
- **Aktiv-Ping:** deckt Felsen, Druckzonen und Anomalien für einige Sekunden auf. Kostet 3 % Batterie und macht Lärm.
- **Scan-Strahl:** holt Daten aus einer aufgedeckten Anomalie in Reichweite. Daten bezahlen den Ausbau.
- **Lärm:** über der Marke nähert sich der Leviathan. Fahrt drosseln oder den leiseren Antrieb einbauen.
- **Station:** nach 1000 m. Batterie voll, Hülle +30 %. Der nächste Sektor ist tiefer, enger und gefährlicher.
- **Zugeklappt:** Der Autopilot fährt langsam und nimmt keinen Schaden. Bei 15 % Batterie hält er an.

## Aufbau

- `game/`: reine Spiellogik ohne Android. `GameEngine.step(state, dt)` liefert neuen Zustand und Ereignisse.
- `GameViewModel`: hält den Zustand (StateFlow) über alle Faltwechsel und sichert ihn beim Verlassen der App.
- `fold/DeckLayout.kt`: wählt das Layout aus `WindowLayoutInfo` und `WindowSizeClass`.
- `ui/`: die Layouts und die Tiefsee-Ansicht. Die Ansicht liest den Zustand nur beim Zeichnen.
- `audio/SoundEngine.kt`, `Feedback.kt`: Klangsynthese und Haptik.
- `falttest.sh`: faltet einen Pixel-Fold-Emulator im laufenden Spiel und prüft Layout und Spielstand.
