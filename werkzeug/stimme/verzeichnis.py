"""Sammelt fertige Aufnahmen ein: verzeichnis.py <Sätze> <Ordner in der App> [Ordner mit neuen Teilen …]
Schreibt index.txt (Schlüssel und Millisekunden) und schwach.txt (was nachgehört werden sollte)."""
import glob, json, os, shutil, struct, sys
from sprache import HIER, schluessel

SCHWACH = .9

def millis(datei):
    """Die Länge steht im letzten Abschnitt der Datei; dafür braucht es kein weiteres Programm. Opus zählt immer in 48 kHz."""
    d = open(datei, "rb").read(); kopf = d.find(b"OpusHead"); ende = d.rfind(b"OggS")
    if d[:4] != b"OggS" or kopf < 0: raise ValueError(f"{datei} ist keine Opus-Aufnahme")
    return round((struct.unpack_from("<q", d, ende + 6)[0] - struct.unpack_from("<H", d, kopf + 10)[0]) / 48)

def main(saetze, ziel, neu, schwach=f"{HIER}/schwach.txt"):
    soll = {schluessel(s): s for s in (z.strip() for z in open(saetze, encoding="utf-8")) if s}; os.makedirs(ziel, exist_ok=True)
    marken = {}
    if os.path.exists(schwach):
        for z in open(schwach, encoding="utf-8"):
            f = z.rstrip("\n").split("\t")
            if len(f) == 4: marken[f[1]] = f
    for ordner in neu:
        for f in glob.glob(f"{ordner}/**/s*.ogg", recursive=True): shutil.copy(f, ziel)
        for l in glob.glob(f"{ordner}/**/liste-*.json", recursive=True):
            # Brach ein Rechner mitten im Schreiben ab, fehlen nur seine Noten; die Aufnahmen aller anderen bleiben.
            try: noten = json.load(open(l, encoding="utf-8"))
            except ValueError: print(f"unlesbar: {l}"); continue
            for x in noten:
                k = x["datei"][:-4]; marken.pop(k, None)
                if x["note"] < SCHWACH: marken[k] = [f"{x['note']:.2f}", k, x["satz"], x["gehoert"].replace("\t", " ").replace("\n", " ")]
    index = []
    for f in sorted(glob.glob(f"{ziel}/s*.ogg")):
        k = os.path.basename(f)[:-4]
        # Was kein Spiel mehr sagt, macht die App nur gross.
        if k not in soll: os.remove(f); continue
        # Eine unvollständige Datei fliegt hinaus und wird beim nächsten Mal neu aufgenommen, statt alle übrigen aufzuhalten.
        try: ms = millis(f)
        except (ValueError, struct.error): ms = 0
        if ms <= 0: print(f"kaputt: {k} {soll[k]}"); os.remove(f); continue
        index.append(f"{k} {ms}")
    da = {z.split()[0] for z in index}
    if index: open(f"{ziel}/index.txt", "w", encoding="utf-8").write("\n".join(index) + "\n")
    elif os.path.exists(f"{ziel}/index.txt"): os.remove(f"{ziel}/index.txt")
    zeilen = sorted("\t".join(f) for k, f in marken.items() if k in da)
    # Ohne eine einzige Aufnahme gibt es auch nichts nachzuhören.
    if da or os.path.exists(schwach): open(schwach, "w", encoding="utf-8").write("".join(z + "\n" for z in zeilen))
    mb = sum(os.path.getsize(f"{ziel}/{k}.ogg") for k in da) / 1e6
    print(f"{len(da)} von {len(soll)} Sätzen aufgenommen, {mb:.1f} MB, {len(zeilen)} zum Nachhören")

if __name__ == "__main__": main(sys.argv[1], sys.argv[2], sys.argv[3:])
