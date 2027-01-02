"""Die Tabelle zum Messplatz (messung.py). Aufruf: messtabelle.py <messung.json oder Protokoll eines Laufs> ...
Je Durchgang zählt der Median seiner Wiederholungen, je Stand der Median der Durchgänge. „rausch“ ist die halbe Breite des 95-%-Bereichs für den Unterschied: Was kleiner ist, hat nichts zu bedeuten."""
import base64, gzip, json, re, statistics as st, sys

# 97,5-%-Punkte der t-Verteilung nach Freiheitsgraden
T = {1: 12.7, 2: 4.30, 3: 3.18, 4: 2.78, 5: 2.57, 6: 2.45, 7: 2.36, 8: 2.31, 9: 2.26, 10: 2.23, 12: 2.18, 15: 2.13, 20: 2.09, 30: 2.04}
def quantile(df): return T[max(k for k in T if k <= df)]
def over(r, i, pick=st.median):
    v = [f[i] for f in r["f"] if f[i] is not None]; return pick(v) if len(v) > 1 else None
def each(r, what): return r[what] / r["n"] if r["n"] > 1 else None
# Name, kleinster Schritt der Zahl (feiner lässt sich nichts unterscheiden), Wert
SHEETS = [("Dauer bis zum ersten Bild, ms", 0, lambda r: r.get("ms")),
          ("Grafik je Bild (GPU-Zeit), ms", 0, lambda r: over(r, 2)),
          ("Ein Bild von Anfang bis Ende, ms", 0, lambda r: over(r, 3)),
          ("Hauptfaden je Bild, ms Rechenzeit", 0, lambda r: each(r, "ui")),
          ("Hauptfaden je Handgriff, ms Rechenzeit", 0, lambda r: r["ui"] or None),
          ("Malfaden je Bild, ms Rechenzeit", 0, lambda r: each(r, "rt")),
          ("Rechenzeit der App je Handgriff, ms", 10, lambda r: r["app"] if r["app"] >= 30 else None),
          ("Rechenzeit des ganzen Emulators je Handgriff, ms", 0, lambda r: r["qemu"]),
          ("Gezeigte Bilder je Handgriff (mehr ist flüssiger)", 1, lambda r: r["n"] if r["n"] > 1 else None),
          ("Verspätete Bilder, %", 5, lambda r: over(r, 4, lambda v: 100 * st.mean(v))),
          ("Bilder, bei denen der Hauptfaden über 16,7 ms brauchte, %", 5, lambda r: over(r, 0, lambda v: 100 * sum(x > 16.7 for x in v) / len(v)))]
MEMORY = [("ganz", "PSS"), ("java", "Java"), ("nativ", "Native"), ("code", "Code")]

def table(jobs, names, value, step=0):
    """Zeilen (Name, alt, neu, Unterschied %, Rauschen %, Durchgänge). Jeder Emulator wird auf seinen eigenen Mittelwert bezogen: Die Rechner von GitHub sind verschieden schnell."""
    out = []
    for name in names:
        raw = dict(A=[], B=[]); rel = dict(A=[], B=[])
        for job in jobs:
            by = {}
            for r in job["rows"]:
                if r["name"] == name and r["stand"] in raw and (v := value(r)) is not None: by.setdefault((r["stand"], r["nr"]), []).append(v)
            runs = {s: [st.median(v) for (t, _), v in by.items() if t == s] for s in raw}
            if not runs["A"] or not runs["B"]: continue
            base = (st.mean(runs["A"]) + st.mean(runs["B"])) / 2
            for s in raw: raw[s] += runs[s]; rel[s] += [v / base if base else 1 for v in runs[s]]
        if not raw["A"]: continue
        a, b = rel["A"], rel["B"]; df = len(a) + len(b) - 2; ma = st.mean(a)
        noise = quantile(df) * (((sum((x - ma) ** 2 for x in a) + sum((x - st.mean(b)) ** 2 for x in b)) / df) * (1 / len(a) + 1 / len(b))) ** .5 if df > 0 else None
        out.append((name, raw["A"], raw["B"], (st.mean(b) / ma - 1) * 100 if ma else 0, None if noise is None else max(noise / (ma or 1), step / (st.mean(raw["A"]) or 1)) * 100, max(raw["A"]) > 0 or max(raw["B"]) > 0))
    return [r for r in out if r[5]]
def line(r):
    name, a, b, diff, noise, _ = r; span = lambda v: f"{st.median(v):9.1f} [{min(v):.1f}-{max(v):.1f}]"
    return f"{name:30} {span(a):30} {span(b):30} {diff:+7.1f} {'-' if noise is None else f'{noise:.1f}':>7} {len(a):2}/{len(b):<2} {mark(diff, noise)}"
def mark(diff, noise): return "" if noise is None or abs(diff) < max(noise, 2) else "***" if abs(diff) > 2 * max(noise, 2) else "*"

def report(data):
    for ort in dict.fromkeys(d["ort"] for d in data):
        jobs = [d for d in data if d["ort"] == ort]; runs = [f"{j.get('teil', '')} {' '.join(dict.fromkeys(r['stand'] + str(r['nr']) for r in j['rows'] if not r['name'].startswith('Anmeldung')))}" for j in jobs]
        print(f"\n################ TABELLE {ort.upper()}, Durchgänge je Emulator: {'; '.join(runs)}"); seen, noisy = [], []
        frames = [dict(j, rows=[r for r in j["rows"] if "f" in r]) for j in jobs]; mems = [dict(j, rows=[r for r in j["rows"] if "mem" in r]) for j in jobs]
        names = lambda js: list(dict.fromkeys(r["name"] for j in js for r in j["rows"]))
        sheets = [(title, table(frames, names(frames), v, step)) for title, step, v in SHEETS] + [(f"Speicher {n}, MB", table(mems, names(mems), lambda r, k=k: r["mem"][k] or None)) for k, n in MEMORY]
        for title, rows in sheets:
            if not rows: continue
            print(f"\n--- {ort}: {title}\n{'':30} {'alt: Median [Spanne]':30} {'neu: Median [Spanne]':30} {'neu-alt%':>7} {'rausch%':>7} Durchgänge")
            for r in rows: print(line(r)); seen += [(title, r)] if mark(r[3], r[4]) else []
            if rows := [r for r in rows if r[4] is not None]: noisy.append((title, st.median(r[4] for r in rows), max(rows, key=lambda r: r[4]), st.median(abs(r[3]) for r in rows), st.mean(r[3] for r in rows), len(rows)))
        print(f"\n--- {ort}: Rauschen je Messgrösse (Median über alle Handgriffe; schlimmster; Median des Unterschieds ohne Vorzeichen; mittlerer Unterschied)")
        for title, mid, worst, off, mean, n in noisy: print(f"{title:62} {mid:6.1f} %  {worst[4]:7.1f} % {worst[0]:30} {off:6.1f} %  {mean:+6.1f} %  {n} Zeilen")
        print(f"\n--- {ort}: Über dem Rauschen ({len(seen)} von {sum(x[5] for x in noisy)} Zeilen; rund 5 % davon sind auch bei gleichen Ständen zu erwarten; *** ist mehr als das Doppelte)")
        for title, r in seen: print(f"{title[:44]:44} {line(r)}")
        for j in jobs: [print("NICHT GEMESSEN:", g) for g in j["gone"]]
    print("################ ENDE DER TABELLE", flush=True)
def load(path):
    text = open(path, encoding="utf-8", errors="replace").read()
    if text.startswith("{"): return json.loads(text)
    return json.loads(gzip.decompress(base64.b64decode("".join(re.findall(r"(?m)(?:^|\s)D:(\S+)$", text)))))
if __name__ == "__main__": report([load(p) for p in sys.argv[1:]])
