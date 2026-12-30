# Erzählstimme der Spiele

Die Stimme gehört keinem echten Menschen: Sie wurde mit Qwen3-TTS VoiceDesign (Apache 2.0) nach einer Beschreibung erfunden.
`erzaehlerin.flac` ist ihre Vorlage. `aufnehmen.py` spricht damit neue Sätze ein, prüft jeden mit einer Spracherkennung und wiederholt, was nicht passt.

## Was wo liegt

- `saetze.txt`: jeder Satz, den die drei Spiele sagen können, und was die Sternenreise ausser den Buchstaben sagt, einer je Zeile. Die Datei entsteht aus den Spielen und wird nie von Hand geändert:
  `./gradlew :app:testHandyDebugUnitTest --tests '*SentencesTest' -Psaetze`. Ohne `-Psaetze` prüft derselbe Test, ob sie noch stimmt.
- `aussprache.txt`: erfundene Wörter und Namen, wie das Modell sie lesen soll und wie die Spracherkennung sie schreiben darf.
- `verzeichnis.py`: legt fertige Aufnahmen nach `spiele/gemeinsam/src/main/assets/stimme`, misst ihre Länge und schreibt `index.txt`.
- `schwach.txt`: Sätze mit einer Note unter 0.9, zum Nachhören (Note, Schlüssel, Satz, was die Spracherkennung verstand).
- `pruefen.py`: prüft Vergleich, Aufteilung und Verzeichnis ohne Sprachmodell.

## Sternenreise

Sie ist eine Seite in JavaScript; ihre Sätze stehen in `spiele/sternenreise/src/main/assets/sternenreise/stimme.txt`. Ändert sich die Seite oder ihr Rahmen, zuerst
`node spiele/sternenreise/src/test/seite/texte.js neu` und danach `saetze.txt` wie oben erneuern. `texte.js` geht jede Verzweigung einmal durch; `alle` zeigt jeden Text neben dem, was die Erzählerin sagt.
Eine Übung liest sie ganz oder gar nicht: Fehlt eine einzige Aufnahme, liest das Gerät die ganze Übung. Buchstaben finden, Anlaute und Wörter bauen liest immer das Gerät, denn einzelne Buchstaben kann die Spracherkennung nicht prüfen.
Auch wenn die Eltern „Langsam sprechen“ wählen, liest das Gerät.

## Aufnehmen

Der Ablauf „Stimme“ auf GitHub beginnt von selbst, sobald sich `saetze.txt` in einem Zweig `claude/…` ändert. Er nimmt auf 16 Rechnern nur auf, was noch fehlt, und legt alles in denselben Zweig.
Fehlt danach noch etwas, startet man ihn nochmals von Hand; er macht dort weiter. Die Aufnahmen lösen selbst keinen Bau der App aus.
Soll ein Satz neu aufgenommen werden: wenn nötig `aussprache.txt` ergänzen, die Datei `<Schlüssel>.ogg` löschen und den Ablauf starten. Derselbe Text ergibt sonst wieder dieselbe Aufnahme.
