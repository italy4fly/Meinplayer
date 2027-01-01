# Filmverzeichnis

`app/src/verzeichnis/assets/filme.bin` sagt der Suche, zu welchem Genre ein Film gehört, wenn der Anbieter keines nennt. Dabei ist die Datei nur in den Apps für Handy, Fold und Fernseher. Gebaut wird sie von Hand, nie von Gradle:

```
pip install pyarrow==27.0.0 fsspec aiohttp
python3 bauen.py laden   ~/filmdaten   # rund 2,5 GB über die Leitung, 0,7 GB auf der Platte; danach genügt der nächste Schritt
python3 bauen.py bauen   ~/filmdaten
python3 bauen.py zeigen  ~/filmdaten 200   # zufällige Einträge zum Durchlesen
python3 bauen.py pruefen                   # ohne die Daten
```

**Quelle:** [Wikidata](https://www.wikidata.org), Abzug vom 28. September 2026, CC0. Gelesen werden die Tabellen [permutans/wikidata-claims](https://huggingface.co/datasets/permutans/wikidata-claims), `-labels`, `-aliases` und `-links`, die jemand daraus gemacht und ebenfalls unter CC0 gestellt hat. Die Fassungen stehen fest in `bauen.py`: Wer das nachbaut, bekommt dieselbe Datei.

`sha256 f1a706c765f5ad69d66fa82f1ee6ea6b272f51a70fbb4bbe8d6dbb348f227c49`

**Was drin ist:** 102 801 lange Filme mit 167 422 Titeln, 1,35 MB. Aufgenommen wird ein Film mit bekanntem Jahr, mindestens einem Genre, das die App kennt, und einem deutschen Namen (oder einem, der für alle Sprachen gilt). Erotikfilme fehlen, und ebenso jeder Film gleichen Namens aus demselben Jahr. Heissen mehrere Filme fast zur selben Zeit gleich, gilt nur, was für alle stimmt.

**Nichts für Kinder:** Trickfilme für Erwachsene, Sexkomödien und was `erwachsen.tsv` nennt, tragen ein Zeichen (729 Titel). Im Kinderprofil nennt die Suche dazu kein Genre aus dem Verzeichnis und schlägt sie nicht vor, und unter „Für die ganze Familie“ stehen sie nirgends. Trägt es ein Film, tragen es auch andere gleichen Namens aus fast demselben Jahr. Auf der Liste steht, was Wikidata nicht verrät und beim Durchsehen auffiel, nicht jeder Film ab 16. Darum verlässt sich das Kinderprofil nicht darauf: Genres aus dem Verzeichnis gelten dort nur bei Kinder-, Familien-, Märchen- und Trickfilmen. Freigeben oder sperren kann das Zeichen nichts, das tun allein die Eltern.

- `genres.tsv`: welches Genre bei Wikidata welchem der App entspricht. Neue, die noch nicht darin stehen, nennt `bauen`.
- `erwachsen.tsv`: einzelne Filme, bei denen von Hand steht, dass sie nichts für Kinder sind, gar nicht hineingehören oder das Zeichen zu Unrecht tragen.
- `klassen.tsv`: was als Film zählt und was als Kurzfilm.
- `schluessel.tsv`: Beispiele, an denen `pruefen` und `GenreDirectoryTest` sehen, dass Python und Kotlin Titel gleich lesen.

Das Format steht über `core/src/main/kotlin/app/meinplayer/core/search/GenreDirectory.kt`. Neue Filme kennt das Verzeichnis nicht: Für eine grössere Version lohnt sich ein neuer Abzug. Dann `STAND`, `FASSUNG` und die Zahlen hier anpassen.

Durchgesehen am 31. Dezember 2026: 200 zufällige Einträge (`zeigen` zieht immer dieselben), verglichen mit Titel und Jahr und mit dem, was über den Film bekannt ist. Viele sind so entlegen, dass sich nur sagen lässt, dass nichts dagegen spricht. Zweifelhaft waren drei, alle so bei Wikidata eingetragen: „Baadshah – Der König der Löwen 2“ (2013) als Horrorfilm, „Wir sind keine Engel“ (1989) als Weihnachtsfilm und der Columbo-Film „Mord nach Rezept“ (1968) nur als Drama, nicht als Krimi.

Am 1. Januar 2027 kamen das Zeichen und die Sexkomödien dazu, aus demselben Abzug. Verglichen mit der Datei davor: 97 neue Titel von 43 Filmen, alle angesehen, alles Sexkomödien; bei 301 Titeln kam nur das Zeichen dazu; sonst ist jeder Eintrag gleich, und keiner fehlt. Danach kamen 188 derbe Komödien und ähnliche Filme auf die Liste, die Wikidata nur als Komödie führt: Bei 331 weiteren Titeln steht jetzt das Zeichen, sonst änderte sich nichts. Mitgezogen wurde ein Namensvetter, „Joyride“ (2022).
