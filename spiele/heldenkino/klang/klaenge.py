"""Erzeugt alle Töne vom Heldenkino selbst: python3 klaenge.py ZIELORDNER (braucht ffmpeg und numpy). Der Vorsatz im Dateinamen hält sie von den Tönen der anderen Spiele getrennt."""
import subprocess, sys
import numpy as np

RATE = 44100
zufall = np.random.default_rng(7)
def zeit(s): return np.arange(int(s * RATE)) / RATE
def leer(s): return np.zeros(int(s * RATE))
def dazu(y, z, ab):
    i = int(ab * RATE); n = min(z.size, y.size - i); y[i:i + n] += z[:n]; return y
def note(n): return 440 * 2 ** ((n - 69) / 12)

# Eine Spieldose: reiner Ton mit wenigen Obertönen, weich angeschlagen, lang verklingend.
def dose(hz, lang=1.6, weich=.008):
    t = zeit(lang)
    return (np.sin(2 * np.pi * hz * t) + .30 * np.sin(2 * np.pi * 2 * hz * t) * np.exp(-t * 3) + .10 * np.sin(2 * np.pi * 4.2 * hz * t) * np.exp(-t * 9)) * np.minimum(1, t / weich) * np.exp(-t * 2.6)

# Ein warmer Teppich darunter, der kaum auffällt.
def flaeche(hz, lang):
    t = zeit(lang); h = np.sin(np.pi * t / lang) ** .7
    return sum(np.sin(2 * np.pi * hz * k * t + p) / k ** 1.6 for k, p in ((1, 0), (2, .7), (3, 1.9))) * h * (1 + .12 * np.sin(2 * np.pi * .4 * t))

def rauschen(lang, tief, hoch):
    n = int(lang * RATE); f = np.fft.rfftfreq(n, 1 / RATE)
    s = (zufall.standard_normal(f.size) + 1j * zufall.standard_normal(f.size)) * np.exp(-(np.log((f + 1) / np.sqrt(tief * hoch)) / np.log(hoch / tief) * 2) ** 2)
    y = np.fft.irfft(s, n); return y / np.abs(y).max()
def huelle(lang, an): t = zeit(lang); return np.minimum(1, t / an) * np.clip((lang - t) / (lang - an), 0, 1) ** 1.6

def plopp(): t = zeit(.13); return np.sin(2 * np.pi * (430 + 900 * t) * t) * np.minimum(1, t / .004) * np.exp(-t * 34)
def stoff(): return rauschen(.34, 500, 2600) * huelle(.34, .12)
def seite(): return dazu(rauschen(.42, 1200, 5200) * huelle(.42, .16), plopp() * .25, .30)
def vorhang(): return rauschen(1.5, 180, 1100) * np.sin(np.pi * zeit(1.5) / 1.5) ** 1.4
def freude():
    y = leer(2.6)
    for i, n in enumerate((72, 76, 79, 84)): dazu(y, dose(note(n)), i * .14)
    return y
def wind(): t = zeit(1.6); return rauschen(1.6, 260, 1500) * np.sin(np.pi * t / 1.6) ** 1.2 * (.7 + .3 * np.sin(2 * np.pi * 2.1 * t))
def licht():
    y = leer(2.4)
    for i, n in enumerate((79, 83, 86, 91, 95)): dazu(y, dose(note(n), 1.6, .03) * .7, i * .11)
    return y
def wasser():
    y = leer(1.7)
    for i in range(11):
        t = zeit(.12); hz = 500 + zufall.uniform(0, 700); dazu(y, np.sin(2 * np.pi * (hz + 1700 * t) * t) * np.sin(np.pi * t / .12) * .6, .1 * i + zufall.uniform(0, .05))
    return y + rauschen(1.7, 500, 2400) * np.sin(np.pi * zeit(1.7) / 1.7) * .16
def ranken():
    y = leer(2.2)
    for i, n in enumerate((60, 64, 67, 69, 72, 76)): dazu(y, dose(note(n), 1.1, .02), i * .15)
    return y
def musik():
    y = leer(2.6)
    for a, n in ((0, 72), (.22, 74), (.44, 76), (.66, 79), (1.0, 76), (1.22, 84)): dazu(y, dose(note(n), 1.3), a)
    return y
def regenbogen():
    y = leer(2.6)
    for i, n in enumerate((72, 74, 76, 79, 81, 84, 86)): dazu(y, dose(note(n), 1.5, .02) * .8, i * .12)
    return y

# Android spielt im Kreis nur, was entpackt unter einem Megabyte bleibt; darum haben die beiden Filmmusiken eine kleinere Abtastrate.
# Die Filmmusik: acht Takte Spieldose über drei ruhigen Akkorden. Alles, was hinten übersteht, klingt vorne weiter, darum hört man die Schleife nicht.
def filmmusik(schlag, akkorde, melodie):
    takt = 4 * schlag; lang = len(akkorde) * takt; y = leer(lang + 4)
    for i, ak in enumerate(akkorde):
        for n in ak: dazu(y, flaeche(note(n), takt * 1.35) * .16, i * takt)
        for k, n in enumerate((ak[0], ak[2], ak[1], ak[2])): dazu(y, dose(note(n + 12), 1.4) * .22, i * takt + k * schlag)
    for a, n in melodie: dazu(y, dose(note(n), 2.0) * .55, a * schlag)
    n = int(lang * RATE); y[:y.size - n] += y[n:]; return y[:n]
C, F, G, a, d = (48, 55, 64), (53, 60, 69), (55, 62, 71), (57, 64, 72), (50, 57, 65)
HELL = [(0, 76), (1, 79), (2, 84), (4, 81), (5, 79), (6, 76), (8, 77), (9, 81), (10, 84), (12, 83), (13, 79), (14, 74), (16, 76), (18, 79), (20, 81), (21, 84), (22, 81), (24, 77), (25, 76), (26, 74), (28, 79), (30, 76)]
STILL = [(0, 72), (2, 76), (4, 79), (8, 77), (10, 72), (12, 74), (16, 72), (18, 69), (20, 72), (24, 74), (26, 71), (28, 72)]

teile = {"plopp": (plopp(), .34), "stoff": (stoff(), .24), "seite": (seite(), .24), "vorhang": (vorhang(), .26), "freude": (freude(), .34), "wind": (wind(), .26), "licht": (licht(), .28), "wasser": (wasser(), .26), "ranken": (ranken(), .30), "musik": (musik(), .32), "regenbogen": (regenbogen(), .30),
         "film_tag": (filmmusik(.56, [C, a, F, G, C, a, d, G], HELL), .50), "film_abend": (filmmusik(.74, [C, C, F, G, a, F, G, C], STILL), .50)}
for name, (y, laut) in teile.items():
    y = y / np.abs(y).max() * laut; schleife = name.startswith("film")
    if not schleife: y = y * np.minimum(1, np.arange(y.size)[::-1] / (RATE * .03)) * np.minimum(1, np.arange(y.size) / (RATE * .002))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-ar", str(16000 if schleife else RATE), "-c:a", "libvorbis", "-q:a", "2" if schleife else "3", "-map_metadata", "-1", f"{sys.argv[1]}/kino_{name}.ogg"],
        input=(y * 32767).astype("<i2").tobytes(), check=True)
