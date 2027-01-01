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

`sha256 9d10f86d724e88a720d15b5dc0eb4e73c3ac01e60d1d69e5f201b200112577a5`

**Was drin ist:** 102 758 lange Filme mit 167 325 Titeln, 1,35 MB. Aufgenommen wird ein Film mit bekanntem Jahr, mindestens einem Genre, das die App kennt, und einem deutschen Namen (oder einem, der für alle Sprachen gilt). Erotikfilme fehlen, und ebenso jeder Film gleichen Namens aus demselben Jahr. Heissen mehrere Filme fast zur selben Zeit gleich, gilt nur, was für alle stimmt.

- `genres.tsv`: welches Genre bei Wikidata welchem der App entspricht. Neue, die noch nicht darin stehen, nennt `bauen`.
- `klassen.tsv`: was als Film zählt und was als Kurzfilm.
- `schluessel.tsv`: Beispiele, an denen `pruefen` und `GenreDirectoryTest` sehen, dass Python und Kotlin Titel gleich lesen.

Das Format steht über `core/src/main/kotlin/app/meinplayer/core/search/GenreDirectory.kt`. Neue Filme kennt das Verzeichnis nicht: Für eine grössere Version lohnt sich ein neuer Abzug. Dann `STAND`, `FASSUNG` und die Zahlen hier anpassen.

Durchgesehen am 31. Dezember 2026: 200 zufällige Einträge (`zeigen` zieht immer dieselben), verglichen mit Titel und Jahr und mit dem, was über den Film bekannt ist. Viele sind so entlegen, dass sich nur sagen lässt, dass nichts dagegen spricht. Zweifelhaft waren drei, alle so bei Wikidata eingetragen: „Baadshah – Der König der Löwen 2“ (2013) als Horrorfilm, „Wir sind keine Engel“ (1989) als Weihnachtsfilm und der Columbo-Film „Mord nach Rezept“ (1968) nur als Drama, nicht als Krimi.
