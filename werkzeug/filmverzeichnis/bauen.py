#!/usr/bin/env python3
"""Baut app/src/verzeichnis/assets/filme.bin: Titel und Jahr vieler Filme mit ihren Genres, aus Wikidata (CC0).

Von Hand aufgerufen, nie von Gradle. Siehe README.md daneben.

    python3 bauen.py laden    ORDNER          holt die nötigen Spalten der Tabellen, rund 2,5 GB (einmal, geht nach einem Abbruch weiter)
    python3 bauen.py bauen    ORDNER          schreibt filme.bin
    python3 bauen.py zeigen   ORDNER [ZAHL]   zufällige Einträge zum Durchlesen
    python3 bauen.py pruefen                  prüft filme.bin und die Schlüssel ohne die Tabellen
"""
import collections, concurrent.futures as cf, os, random, re, shutil, struct, sys, time, unicodedata, urllib.request, zlib

HIER = os.path.dirname(os.path.abspath(__file__))
ZIEL = os.path.join(HIER, '../../app/src/verzeichnis/assets/filme.bin')

# Alle vier Tabellen entstanden aus demselben Abzug wikidata-20260928-all.json.bz2. Die Fassung ist festgenagelt: Gleiche Quelle, gleiche Datei.
STAND = 20260928
QUELLE = 'https://huggingface.co/datasets/permutans/wikidata-%s/resolve/%s/%s'
FASSUNG = {
    'claims': '39e6837bef8b6f982fbf23acd19134e882400db7', 'labels': '51005b1a1495beae6371838584ad73eaf170ebc9',
    'aliases': '6ac11164399601dc6cc24c39a65d03b90c4dccc7', 'links': 'd2c5407062b8d33c7452672f3d4ac3d71190a093',
}
TEILE = 86
# „mul“ ist der Name, der für alle Sprachen gilt: Wo er steht, fehlt der deutsche oft.
NAMEN = [('labels', 'de'), ('labels', 'mul'), ('aliases', 'de'), ('aliases', 'mul'), ('links', 'dewiki'), ('links', 'enwiki')]

# Die Reihenfolge der Bits gehört zum Dateiformat (siehe GenreDirectory.kt): nie umstellen, nur hinten ergänzen.
GENRES = 'ACTION ADVENTURE ANIMATION ANIME BIOGRAPHY DOCU DRAMA FAMILY FANTASY HISTORY HEIMAT HORROR KIDS COMEDY WAR CRIME ROMANCE FAIRY MUSIC MYSTERY SCIFI SPORT THRILLER WESTERN CHRISTMAS'.split()
BIT = {g: 1 << i for i, g in enumerate(GENRES)}
ERWACHSEN = 1 << 25  # kein Genre, sondern das Zeichen dahinter: nichts für Kinder. Auch diese Stelle gehört zum Format.
assert len(GENRES) <= 25
EROTIK = 1 << 31  # nur hier: Solche Filme kommen nicht hinein.


# ---- Schlüssel; muss Zeichen für Zeichen dasselbe ergeben wie GenreDirectory.kt ----

def schluessel(titel):
    """Klein, ohne Akzente, ß als ss, „und“ und „and“ wie „&“ weggelassen, dann nur Buchstaben und Ziffern."""
    t = unicodedata.normalize('NFD', titel.lower().replace('ß', 'ss'))
    kurz = re.sub(' (?:und|and)(?= )', ' ', t)
    return ''.join(c for c in kurz if c <= '\uffff' and (unicodedata.category(c)[0] == 'L' or unicodedata.category(c) == 'Nd'))

def pruefzahl(key):
    """FNV-1a mit 64 Bit, auf 39 gefaltet: So bleibt jeder Eintrag eine positive Zahl."""
    h = 0xcbf29ce484222325
    for b in key.encode(): h = (h ^ b) * 0x100000001b3 & 0xffffffffffffffff
    return (h >> 39 ^ h) & (1 << 39) - 1


# ---- Laden ----

def teil(ziel, i):
    """Aus 44 GB nur drei Eigenschaften: was es ist, welches Genre, wann erschienen."""
    import fsspec, pyarrow as pa, pyarrow.compute as pc, pyarrow.parquet as pq
    pfad = f'{ziel}/claims-{i:02d}.parquet'
    if os.path.exists(pfad): return i, 0
    klassen = pa.array(sorted(lies('klassen.tsv')))
    quelle = fsspec.filesystem('https', client_kwargs={'trust_env': True}).open(QUELLE % ('claims', FASSUNG['claims'], f'all/part-{i:02d}-of-{TEILE}.parquet'), block_size=8 << 20, cache_type='bytes')
    p = pq.ParquetFile(quelle, pre_buffer=True); out = []
    for g in range(p.num_row_groups):
        t = p.read_row_group(g, columns=['id', 'property', 'rank', 'datavalue.id', 'datavalue.time', 'datavalue.precision.precision__integer'])
        t = t.filter(pc.and_(pc.is_in(t['property'], pa.array(['P31', 'P136', 'P577'])), pc.not_equal(t['rank'], 'deprecated'))).combine_chunks()
        if not t.num_rows: continue
        d = t['datavalue'].chunk(0); genau = pc.struct_field(pc.struct_field(d, 'precision'), 'precision__integer')
        t = pa.table({'id': t['id'], 'p': t['property'], 'v': pc.struct_field(d, 'id'), 't': pc.struct_field(d, 'time'), 'genau': genau})
        # „1950er Jahre“ ist kein Jahr: Erst ab Genauigkeit 9 stimmt es.
        wahr = lambda x: pc.fill_null(x, False)
        out.append(t.filter(wahr(pc.or_(pc.or_(pc.and_(pc.equal(t['p'], 'P31'), wahr(pc.is_in(t['v'], klassen))), pc.and_(pc.equal(t['p'], 'P136'), pc.is_valid(t['v']))),
                                     pc.and_(pc.equal(t['p'], 'P577'), wahr(pc.and_(pc.greater_equal(t['genau'], 9), pc.starts_with(t['t'], '+'))))))).select(['id', 'p', 'v', 't']))
    t = pa.concat_tables(out); pq.write_table(t, pfad + '.neu'); os.replace(pfad + '.neu', pfad)
    return i, t.num_rows

def versuche(ziel, i):
    """Die Leitung reisst bei so vielen Teilen gern einmal ab."""
    for n in range(4):
        try: return teil(ziel, i)
        except Exception as e: grund = repr(e)[:200]; time.sleep(5 * 3 ** n)
    raise RuntimeError(f'Teil {i}: {grund}')

def laden(ziel):
    os.makedirs(ziel, exist_ok=True)
    for art, sprache in NAMEN:
        pfad = f'{ziel}/{art}-{sprache}.parquet'
        if os.path.exists(pfad): continue
        with urllib.request.urlopen(QUELLE % (art, FASSUNG[art], f'{sprache}/part-0-of-1.parquet')) as r, open(pfad + '.neu', 'wb') as f: shutil.copyfileobj(r, f, 1 << 20)
        os.replace(pfad + '.neu', pfad); print(art, sprache, flush=True)
    offen = [i for i in range(TEILE) if not os.path.exists(f'{ziel}/claims-{i:02d}.parquet')]; fehl = 0
    with cf.ProcessPoolExecutor(int(os.environ.get('GLEICHZEITIG', 4)), max_tasks_per_child=1) as pool:
        for a in cf.as_completed([pool.submit(versuche, ziel, i) for i in offen]):
            try: print('Teil %d: %d Zeilen' % a.result(), flush=True)
            except Exception as e: fehl += 1; print('Fehlt noch:', e, flush=True)
    if fehl: sys.exit(f'{fehl} Teile fehlen: noch einmal aufrufen.')


# ---- Bauen ----

def lies(name):
    """Kennung → Rest der Zeile. Zeilen mit # sind Erklärungen."""
    with open(os.path.join(HIER, name), encoding='utf-8') as f: return {z.split('\t')[0]: z.rstrip('\n').split('\t')[1:] for z in f if z.strip() and z[0] != '#'}

def maske(text):
    if text == '-': return 0
    if text == 'EROTIK': return EROTIK
    return sum(ERWACHSEN if g == 'ERWACHSEN' else BIT[g] for g in set(text.split(',')))

def namen(m): return ' '.join([g for g in GENRES if m & BIT[g]] + ['ERWACHSEN'] * bool(m & ERWACHSEN))

def filme(ziel):
    """Kennung → Genres, Jahr, Kurzfilm?, Namen und ob es einen deutschen gibt."""
    import pyarrow as pa, pyarrow.compute as pc, pyarrow.parquet as pq
    klassen = {k: (art == 'kurz', maske(g)) for k, (_, art, g) in lies('klassen.tsv').items()}
    genres = {k: maske(g) for k, (_, g) in lies('genres.tsv').items()}
    alle = pa.concat_tables(pq.read_table(f'{ziel}/claims-{i:02d}.parquet') for i in range(TEILE))
    nur = lambda p: alle.filter(pc.equal(alle['p'], p))
    F = {}; art = nur('P31')
    for i, v in zip(art['id'].to_pylist(), art['v'].to_pylist()):
        f = F.setdefault(i, {'genres': 0, 'jahr': 0, 'kurz': False, 'namen': set(), 'deutsch': False, 'bekannt': False})
        kurz, m = klassen[v]; f['kurz'] |= kurz; f['genres'] |= m
    ids = pa.array(list(F)); fremd = collections.Counter()
    t = nur('P136'); t = t.filter(pc.is_in(t['id'], ids))
    for i, v in zip(t['id'].to_pylist(), t['v'].to_pylist()):
        if v in genres: F[i]['genres'] |= genres[v]
        else: fremd[v] += 1
    if fremd: print('Nicht in genres.tsv:', fremd.most_common(20))
    for i, (_, _, was) in lies('erwachsen.tsv').items():
        if i in F: F[i]['genres'] = F[i]['genres'] & ~ERWACHSEN if was == 'JUGENDFREI' else F[i]['genres'] | {'ERWACHSEN': ERWACHSEN, 'EROTIK': EROTIK}[was]
        else: print('In erwachsen.tsv, aber kein Film:', i)
    t = nur('P577'); t = t.filter(pc.is_in(t['id'], ids))
    # Gezählt wird das erste Mal, wie bei den Filmdatenbanken der Anbieter.
    for i, z in zip(t['id'].to_pylist(), t['t'].to_pylist()):
        j = int(z[1:].split('-')[0])
        if 1880 <= j <= 2135: F[i]['jahr'] = min(F[i]['jahr'] or j, j)
    # „Titel (Film)“, „Titel (2019)“ und „Titel (US-Film, 2019)“ heissen alle einfach „Titel“.
    zusatz = re.compile(r'\s*\((?:[^)]*film[^)]*|[^)]*\d{4}[^)]*)\)\s*$', re.I)
    for n, (art, sprache) in enumerate(NAMEN):
        for b in pq.ParquetFile(f'{ziel}/{art}-{sprache}.parquet').iter_batches(200_000, columns=['id', 'title' if art == 'links' else 'value']):
            b = b.filter(pc.is_in(b['id'], ids))
            for i, name in zip(b[0].to_pylist(), b[1].to_pylist()):
                if name is None: continue
                k = schluessel(zusatz.sub('', name))
                if len(k) >= 1: F[i]['namen'].add(k)
                if art == 'labels' or sprache == 'dewiki': F[i]['deutsch'] = True; F[i].setdefault('titel', zusatz.sub('', name))
                if art == 'links': F[i]['bekannt'] = True
    return F

def eintraege(F):
    """(Schlüssel, Jahr) → (Genres, gibt es den Titel nur einmal?, Filme)"""
    unter = collections.defaultdict(list)
    for i, f in F.items():
        for k in f['namen']: unter[k].append(i)
    out = {}; weg = collections.Counter()
    for i, f in F.items():
        if f['kurz'] or not f['jahr'] or not f['deutsch'] or not f['genres'] & ~ERWACHSEN or f['genres'] & EROTIK: continue
        for k in f['namen']:
            m = f['genres']; nah = [F[j] for j in unter[k] if j != i and F[j]['jahr'] and abs(F[j]['jahr'] - f['jahr']) <= 1]
            # Gleicher Titel, fast gleiches Jahr: Dann gilt nur, was für alle stimmt. Unbekannte Namensvettern ohne jeden Artikel zählen nicht.
            if any(j['genres'] & EROTIK for j in nah): weg['erotisch'] += 1; continue
            for j in nah:
                if j['bekannt']: m &= j['genres']
            # Beim Zeichen ist es umgekehrt: Trägt es einer der Namensvettern, tragen es alle.
            m &= ~ERWACHSEN
            if m and any(j['genres'] & ERWACHSEN for j in nah + [f]): m |= ERWACHSEN
            if not m: weg['uneinig'] += 1; continue
            alt = out.get((k, f['jahr'])); out[k, f['jahr']] = (m & alt[0] if alt else m, len(unter[k]) == 1, (alt[2] if alt else []) + [i])
    for k in [k for k, v in out.items() if not v[0] & ~ERWACHSEN]: del out[k]; weg['uneinig'] += 1
    return out, weg

def packen(E):
    haeufig = collections.Counter(m for m, _, _ in E.values()); masken = sorted(haeufig, key=lambda m: (-haeufig[m], m)); nr = {m: n for n, m in enumerate(masken)}
    assert len(masken) < 1 << 15
    wer = collections.defaultdict(set)
    for k, _ in E: wer[pruefzahl(k)].add(k)
    doppelt = {h for h, k in wer.items() if len(k) > 1}
    if doppelt: print('Gleiche Prüfzahl, weggelassen:', [sorted(wer[h]) for h in doppelt])
    zeilen = sorted(h << 24 | j - 1880 << 16 | einmal << 15 | nr[m] for (k, j), (m, einmal, _) in E.items() if (h := pruefzahl(k)) not in doppelt)
    kopf = b'MPGF' + struct.pack('>BIII', 1, STAND, len(masken), len(zeilen)); rest = struct.pack(f'>{len(masken)}I', *masken) + struct.pack(f'>{len(zeilen)}Q', *zeilen)
    return kopf + struct.pack('>I', zlib.crc32(rest, zlib.crc32(kopf))) + rest

def bauen(ziel):
    F = filme(ziel); E, weg = eintraege(F); roh = packen(E)
    os.makedirs(os.path.dirname(ZIEL), exist_ok=True)
    with open(ZIEL, 'wb') as f: f.write(roh)
    drin = {i for v in E.values() for i in v[2]}
    print(f'{len(F)} Filme, davon {len(drin)} mit {len(E)} Titeln übernommen, {len(roh)} Bytes, gepackt {len(zlib.compress(roh, 9))}. Weggelassen: {dict(weg)}')
    print(collections.Counter(g for i in drin for g in GENRES if F[i]['genres'] & BIT[g]).most_common())

def zeigen(ziel, zahl=200):
    F = filme(ziel); E, _ = eintraege(F); wahl = random.Random(48).sample(sorted(E), zahl)
    for k, j in wahl:
        m, einmal, wer = E[k, j]; print(j, F[wer[0]]['titel'], '' if schluessel(F[wer[0]]['titel']) == k else f'[{k}]', '|', namen(m), '|', 'einmalig' if einmal else '', ' '.join(wer))

def pruefen():
    roh = open(ZIEL, 'rb').read(); version, stand, masken, zahl, summe = struct.unpack('>BIIII', roh[4:21])
    assert roh[:4] == b'MPGF' and version == 1 and len(roh) == 21 + 4 * masken + 8 * zahl and summe == zlib.crc32(roh[21:], zlib.crc32(roh[:17])), 'Datei beschädigt'
    e = struct.unpack(f'>{zahl}Q', roh[21 + 4 * masken:]); assert list(e) == sorted(set(e)) and e[-1] < 1 << 63 and all(x & 0x7fff < masken for x in e)
    for titel, (key, h) in lies('schluessel.tsv').items(): assert (schluessel(titel), '%010x' % pruefzahl(key)) == (key, h), titel
    print(f'In Ordnung: Stand {stand}, {zahl} Titel, {len(roh)} Bytes')

if __name__ == '__main__':
    was = {'laden': laden, 'bauen': bauen, 'zeigen': lambda z, n=200: zeigen(z, int(n)), 'pruefen': pruefen}.get(sys.argv[1] if len(sys.argv) > 1 else '')
    was(*sys.argv[2:]) if was else sys.exit(__doc__)
