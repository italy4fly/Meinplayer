"""Prüft ohne Sprachmodell, was sich ohne prüfen lässt: python3 pruefen.py"""
import json, os, struct, tempfile
import verzeichnis
from sprache import aehnlich, aussprache, offen, schluessel, sprich

def ogg(datei, ms):
    kopf = b"OggS\0\2" + bytes(8) + b"\0" * 13 + b"OpusHead\1\1" + struct.pack("<H", 312)
    open(datei, "wb").write(kopf + b"OggS\0\4" + struct.pack("<q", ms * 48 + 312) + b"\0" * 13)

worte = aussprache()
assert schluessel("Hallo.") == "s" + "f9e140bd0247"
assert sprich("Schau, der Ball ist riesengross. Weiss.", worte) == "Schau, der Ball ist riesengroß. Weiß."
assert sprich("Das Wasser ist nass.", worte) == "Das Wasser ist nass."
assert sprich("Kiro läuft.", {"Kiro": ("Kieroh", [])}) == "Kieroh läuft." and sprich("Ja.", {"Ja.": ("Jaa.", [])}) == "Jaa."
assert aehnlich("Sonnenflitz macht es hell.", "Sonnen Flitz macht es hell.", worte) == 1
assert aehnlich("Mondenhupf ist wieder da.", "Mondenhopf ist wieder da.", worte) == 1
assert aehnlich("Danke, Nelja.", "Danke, Nelia!", worte) == 1 and aehnlich("Drei Äpfel, bitte.", "3 Äpfel bitte.", worte) == 1
assert aehnlich("Danke, Nelja.", "Danke, Peter.", worte) < .9 and aehnlich("Die Ente ist froh.", "Die Tante ist froh.", worte) < 1
assert aehnlich("Ein Herz.", "Ein Habs.", worte) < .9 and aehnlich("Runa, die Dächsin.", "Runa, die Dexin.", worte) == 1
assert aehnlich("Das ist Glimma.", "Das ist Glimmer.", worte) == 1 and aehnlich("Ein Wolli zieht ein.", "Ein Wolly zieht ein.", worte) == 1 and aehnlich("Mumpel hat eine Säge.", "Der Onkel hat eine Säge.", worte) < .9
assert aehnlich("Eins, zwei, drei, vier, fünf, sechs, sieben, acht, neun, zehn. Elf, zwölf.", "1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12.", worte) > .9
assert aehnlich("Zwei plus drei ist fünf.", "2 + 3 = 5", worte) == 1 and aehnlich("Zwölf minus neun ist drei.", "12 - 9 ist 3.", worte) == 1
assert aehnlich("Du hast einunddreissig Sticker.", "Du hast 31 Sticker.", worte) == 1 and aehnlich("Drei minus drei ist null.", "3 minus 3 ist 0.", worte) == 1
assert aehnlich("Sieben plus acht ist fünfzehn.", "7 plus 8 ist 16.", worte) <= .8 and aehnlich("Fünf minus zwei ist drei.", "Fünf minus zwei ist dreizehn.", worte) <= .8
assert aehnlich("Vierzehn minus eins ist dreizehn.", "Vierzehn minus zwei ist dreizehn.", worte) <= .8 and aehnlich("Vier minus drei ist eins.", "4 - 3 = 1", worte) > .9
assert aehnlich("Ein neuer Sticker für dein Album.", "Einen neuen Sticker für dein Album.", worte) > .9
assert aehnlich("Dreimal hüpfen.", "3-mal hüpfen.", worte) == 1 and aehnlich("Nimm eins weg.", "Nimm 1 weg.", worte) > .9
with tempfile.TemporaryDirectory() as t:
    s = ["Eins.", "Zwei.", "Drei.", "Vier."]; open(f"{t}/s.txt", "w").write("\n".join(s)); os.makedirs(f"{t}/app"); os.makedirs(f"{t}/neu/teil-0")
    ogg(f"{t}/app/{schluessel('Zwei.')}.ogg", 700); ogg(f"{t}/app/s000000000000.ogg", 700)
    assert offen(s, f"{t}/app", 0, 2) == ["Eins.", "Vier."] and offen(s, f"{t}/app", 1, 2) == ["Drei."] and offen(s, None, 0, 1) == s
    ogg(f"{t}/neu/teil-0/{schluessel('Eins.')}.ogg", 1234); open(f"{t}/neu/teil-0/{schluessel('Drei.')}.ogg", "wb").write(b"OggS"); open(f"{t}/neu/liste-1.json", "w").write('[{"satz": "Vi')
    json.dump([dict(satz="Eins.", datei=schluessel("Eins.") + ".ogg", note=.7, gehoert="Heins"), dict(satz="Drei.", datei=schluessel("Drei.") + ".ogg", note=1, gehoert="Drei")], open(f"{t}/neu/teil-0/liste-0.json", "w"))
    for _ in range(2):
        verzeichnis.main(f"{t}/s.txt", f"{t}/app", [f"{t}/neu"], f"{t}/schwach.txt")
        assert dict(z.split() for z in open(f"{t}/app/index.txt")) == {schluessel("Eins."): "1234", schluessel("Zwei."): "700"}
        assert open(f"{t}/schwach.txt").read() == f"0.70\t{schluessel('Eins.')}\tEins.\tHeins\n"
with tempfile.TemporaryDirectory() as t:
    # Kein einziger Teil ist gelungen: Dann entsteht auch nichts, was in den Zweig käme.
    open(f"{t}/s.txt", "w").write("Eins."); verzeichnis.main(f"{t}/s.txt", f"{t}/app", [f"{t}/fehlt"], f"{t}/schwach.txt"); assert os.listdir(f"{t}/app") == [] and not os.path.exists(f"{t}/schwach.txt")
print("alles gut")
