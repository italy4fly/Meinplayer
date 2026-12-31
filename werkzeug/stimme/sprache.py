"""Was Aufnehmen und Verzeichnis gemeinsam brauchen: Dateinamen, Aussprache und der Vergleich mit dem Gehörten. Kommt ohne fremde Pakete aus."""
import difflib, hashlib, os, re

HIER = os.path.dirname(os.path.abspath(__file__))
EINER = "null ein zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn".split()
ZEHNER = "- - zwanzig dreissig vierzig fünfzig sechzig siebzig achtzig neunzig".split()
ZAHLEN = {str(n): EINER[n] if n < 20 else (EINER[n % 10] + "und" if n % 10 else "") + ZEHNER[n // 10] for n in range(100)}
# Dieselbe Regel wie forEar in Voices.kt: „gross“ mit ss läse das Modell mit kurzem o.
LANG = re.compile(r"(?i)(gro|grö|blo|sto|stö|fu|fü|sü|grü|stra|spa|drau|\w(?:ei|ie))ss(?!ch)|\bauss(?=er)")

def schluessel(satz): return "s" + hashlib.sha1(satz.encode()).hexdigest()[:12]
def ziffern(t):
    """Die Spracherkennung schreibt gern „2 + 3 = 5“. Für den Vergleich stehen überall Wörter."""
    t = re.sub(r"(?<=\d)\s*[-−–]\s*(?=\d)", " minus ", t.lower()).replace("+", " plus ").replace("=", " ist ")
    return re.sub(r"\d+", lambda m: ZAHLEN.get(m[0], ""), t).replace("ß", "ss")
def nackt(t): return re.sub(r"[^a-zäöü]", "", ziffern(t))
def zahlen(t):
    """Die Zahlen eines Satzes der Reihe nach. Eine „1“ steht hier als „ein“, darum heisst „eins“ gleich."""
    return ["ein" if w == "eins" else w for w in re.findall(r"[a-zäöü]+", ziffern(t)) if w == "eins" or w in ZAHLEN.values()]

def aussprache(datei=f"{HIER}/aussprache.txt"):
    """Je Zeile „geschrieben = gesprochen = auch richtig gehört, …“; die letzten zwei dürfen leer sein."""
    worte = {}
    for z in open(datei, encoding="utf-8"):
        z = z.split("#")[0].strip()
        if not z: continue
        f = [x.strip() for x in z.split("=")] + ["", ""]
        worte[f[0]] = (f[1] or f[0], [x.strip() for x in f[2].split(",") if x.strip()])
    return worte

def sprich(satz, worte):
    """Was dem Modell vorgelegt wird. Ein ganzer Satz in der Datei geht einzelnen Wörtern vor."""
    if satz in worte: return worte[satz][0]
    t = LANG.sub(lambda m: m[0][:-2] + "ß", satz)
    for w, (laut, _) in worte.items(): t = re.sub(rf"\b{re.escape(w)}\b", lambda _: laut, t)
    return t

def aehnlich(satz, gehoert, worte):
    """1 heisst Wort für Wort verstanden. Erfundene Namen kennt keine Spracherkennung; eine ähnliche Schreibweise an ihrer Stelle zählt als richtig."""
    soll, ist = nackt(satz), nackt(gehoert)
    for w, (laut, auch) in worte.items():
        # Steht der ganze Satz in der Datei, gälte sonst auch ein falsch gesprochener als richtig.
        if w == satz: continue
        name = nackt(w)
        if not re.search(rf"\b{re.escape(w)}\b", satz) or name in ist: continue
        formen = {nackt(x) for x in [laut, *auch]} - {""}
        treffer = next((f for f in sorted(formen, key=len, reverse=True) if f in ist), None)
        if not treffer:
            ab = soll.index(name); stellen = [ist[i:i + n] for i in range(max(0, ab - 4), ab + 5) for n in range(max(2, len(name) - 2), len(name) + 3) if i + n <= len(ist)]
            bester = max(stellen, key=lambda s: difflib.SequenceMatcher(None, name, s).ratio(), default="")
            if difflib.SequenceMatcher(None, name, bester).ratio() >= .7: treffer = bester
        if treffer: ist = ist.replace(treffer, name, 1)
    gleich = difflib.SequenceMatcher(None, soll, ist).ratio()
    # „Fünfzehn“ und „sechzehn“ klingen für den Vergleich fast gleich, ein Kind lernte aber falsch zu rechnen. Jede Zahl muss darum an ihrer Stelle zu hören sein.
    rest = iter(zahlen(gehoert))
    # „ein“ ist im Satz meistens keine Zahl und muss nicht so gehört werden.
    return gleich if all(z in rest for z in zahlen(re.sub(r"(?i)\bein\b", "", satz))) else min(gleich, .8)

def offen(saetze, fertig, teil, teile):
    """Erst weglassen, was es schon gibt, dann verteilen: So haben auch beim zweiten Mal alle Rechner gleich viel zu tun."""
    return [s for s in saetze if not (fertig and os.path.exists(f"{fertig}/{schluessel(s)}.ogg"))][teil::teile]
