"""Erzeugt alle Töne von Inselretter selbst: python3 klaenge.py ZIELORDNER (braucht ffmpeg und numpy). Der Vorsatz im Dateinamen hält sie von den Tönen der anderen Spiele getrennt."""
import subprocess, sys
import numpy as np

RATE = 44100
zufall = np.random.default_rng(11)
def zeit(s): return np.arange(int(s * RATE)) / RATE
def leer(s): return np.zeros(int(s * RATE))
def dazu(y, z, ab):
    i = int(ab * RATE); n = min(z.size, y.size - i); y[i:i + n] += z[:n]; return y
def note(n): return 440 * 2 ** ((n - 69) / 12)

# Ein Marimbaton: warm, hölzern, kurz. Alle Pfeile liegen auf derselben Fünftonleiter, darum klingt jeder Weg wie eine kleine Melodie.
def holz(hz, lang=.7):
    t = zeit(lang)
    return (np.sin(2 * np.pi * hz * t) * np.exp(-t * 6.5) + .28 * np.sin(2 * np.pi * 3.93 * hz * t) * np.exp(-t * 26) + .10 * np.sin(2 * np.pi * hz / 2 * t) * np.exp(-t * 8)) * np.minimum(1, t / .005)
# Eine Schiffsglocke aus der Ferne.
def glocke(hz, lang=1.8):
    t = zeit(lang)
    return sum(a * np.sin(2 * np.pi * hz * k * t) * np.exp(-t * v) for k, a, v in ((1, 1, 2.4), (2.0, .35, 3.4), (2.76, .22, 5), (5.4, .06, 9))) * np.minimum(1, t / .01)
def rauschen(lang, tief, hoch):
    n = int(lang * RATE); f = np.fft.rfftfreq(n, 1 / RATE)
    s = (zufall.standard_normal(f.size) + 1j * zufall.standard_normal(f.size)) * np.exp(-(np.log((f + 1) / np.sqrt(tief * hoch)) / np.log(hoch / tief) * 2) ** 2)
    y = np.fft.irfft(s, n); return y / np.abs(y).max()
def bogen(lang, hoch=1.0): return np.sin(np.pi * zeit(lang) / lang) ** hoch

def plopp(): t = zeit(.13); return np.sin(2 * np.pi * (430 + 900 * t) * t) * np.minimum(1, t / .004) * np.exp(-t * 34)
def seite(): return dazu(rauschen(.46, 900, 4200) * bogen(.46, 1.3), plopp() * .25, .32)
def laden(): return dazu(dazu(leer(.6), holz(note(67), .5), 0), holz(note(74), .5) * .8, .09)
def graben():
    y = leer(1.1)
    for i in range(5): dazu(y, rauschen(.20, 260, 1500) * bogen(.20, .8) * (.8 + .2 * (i % 2)), i * .19)
    return y
def platsch():
    y = rauschen(.9, 420, 2200) * bogen(.9, 1.6) * .45
    for i in range(7): t = zeit(.12); hz = 480 + zufall.uniform(0, 500); dazu(y, np.sin(2 * np.pi * (hz + 1500 * t) * t) * bogen(.12) * .5, .06 + i * .09)
    return y
def licht():
    y = leer(2.0)
    for i, n in enumerate((76, 79, 81, 84, 88)): dazu(y, glocke(note(n), 1.3) * .5, i * .13)
    return y
# Die Kurbel klickt achtmal, dann setzt die Brücke weich auf.
def kurbel():
    y = leer(1.5)
    for i in range(8): dazu(y, holz(note(55 + i), .22) * .55, i * .12)
    return dazu(y, holz(note(48), .5), 1.02)
def freude():
    y = leer(2.6)
    for a, n in ((0, 72), (.13, 76), (.26, 79), (.39, 81), (.60, 84)): dazu(y, holz(note(n), 1.0), a); dazu(y, glocke(note(n), 1.6) * .25, a)
    return y
def hm(): return dazu(dazu(leer(.8), holz(note(69), .5), 0), holz(note(67), .5) * .9, .17)
def hopp(): t = zeit(.30); return np.sin(2 * np.pi * (260 * t + 420 * t * t)) * np.minimum(1, t / .01) * np.exp(-t * 11)
# Der Motor tuckert leise und rund. Zwei Sekunden, zwölf ganze Stösse: So hört man die Schleife nicht.
def tuckern():
    n = int(2 * RATE); y = np.zeros(n)
    for i in range(12):
        t = zeit(.16); s = np.sin(2 * np.pi * (92 if i % 2 else 104) * t) * np.minimum(1, t / .012) * np.exp(-t * 26); a = int(i * n / 12); k = (a + np.arange(s.size)) % n; y[k] += s
    return y

teile = {"hoch": (holz(note(79)), .34), "rechts": (holz(note(76)), .34), "links": (holz(note(74)), .34), "runter": (holz(note(72)), .34), "plopp": (plopp(), .32), "seite": (seite(), .22), "laden": (laden(), .32), "graben": (graben(), .22), "platsch": (platsch(), .22),
         "licht": (licht(), .26), "kurbel": (kurbel(), .28), "glocke": (dazu(glocke(note(76)), glocke(note(81), 1.4) * .7, .28), .24), "freude": (freude(), .32), "hm": (hm(), .26), "hopp": (hopp(), .26), "tuckern": (tuckern(), .50)}
for name, (y, laut) in teile.items():
    y = y / np.abs(y).max() * laut; schleife = name == "tuckern"
    if not schleife: y = y * np.minimum(1, np.arange(y.size)[::-1] / (RATE * .03)) * np.minimum(1, np.arange(y.size) / (RATE * .002))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-ar", str(RATE), "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1", f"{sys.argv[1]}/insel_{name}.ogg"],
        input=(y * 32767).astype("<i2").tobytes(), check=True)
