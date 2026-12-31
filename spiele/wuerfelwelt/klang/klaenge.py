"""Erzeugt alle Töne von Würfelwelt selbst: python3 klaenge.py ZIELORDNER (braucht ffmpeg und numpy). Der Vorsatz im Dateinamen hält sie von den Tönen der anderen Spiele getrennt."""
import subprocess, sys
import numpy as np

RATE = 44100
zufall = np.random.default_rng(46)
def zeit(s): return np.arange(int(s * RATE)) / RATE
def leer(s): return np.zeros(int(s * RATE))
def dazu(y, z, ab):
    i = int(ab * RATE); n = min(z.size, y.size - i); y[i:i + n] += z[:n]; return y
def note(n): return 440 * 2 ** ((n - 69) / 12)
def rauschen(lang, tief, hoch):
    n = int(lang * RATE); f = np.fft.rfftfreq(n, 1 / RATE)
    s = (zufall.standard_normal(f.size) + 1j * zufall.standard_normal(f.size)) * np.exp(-(np.log((f + 1) / np.sqrt(tief * hoch)) / np.log(hoch / tief) * 2) ** 2)
    y = np.fft.irfft(s, n); return y / np.abs(y).max()
def bogen(lang, hoch=1.0): return np.sin(np.pi * zeit(lang) / lang) ** hoch

# Eine gezupfte Kalimba: weich, mit einem kurzen metallischen Anfang. Das ist die Stimme dieses Spiels; je höher gebaut wird, desto höher klingt sie.
def zunge(hz, lang=.9):
    t = zeit(lang)
    return (np.sin(2 * np.pi * hz * t) * np.exp(-t * 5) + .20 * np.sin(2 * np.pi * hz * 2.0 * t) * np.exp(-t * 9) + .13 * np.sin(2 * np.pi * hz * 5.4 * t) * np.exp(-t * 34)) * np.minimum(1, t / .003)
# Etwas Weiches fällt auf Filz: ein kurzer dumpfer Stoss und ein wenig Stoff.
def stoss(hz, stoff, tief, hoch, lang=.24):
    t = zeit(lang); return np.sin(2 * np.pi * (hz * t + hz * .25 * np.exp(-t * 40) / 40)) * np.exp(-t * 26) * np.minimum(1, t / .003) + stoff * rauschen(lang, tief, hoch) * np.exp(-t * 38) * np.minimum(1, t / .004)

def weich(): return stoss(150, .30, 250, 1200)
def stein(): return dazu(stoss(215, .40, 900, 3000), stoss(330, .2, 900, 3000) * .35, .035)
def holz(): return dazu(stoss(300, .18, 500, 2000), stoss(455, .1, 500, 2000) * .5, .012)
def glas():
    y = leer(.8)
    for n, a, v in ((88, 1, 9), (95, .5, 12), (100, .3, 16)): t = zeit(.8); y += a * np.sin(2 * np.pi * note(n) * t) * np.exp(-t * v) * np.minimum(1, t / .004)
    return y
def platsch():
    y = rauschen(.7, 420, 2000) * bogen(.7, 1.7) * .45
    for i in range(5): t = zeit(.12); hz = 460 + zufall.uniform(0, 420); dazu(y, np.sin(2 * np.pi * (hz + 1400 * t) * t) * bogen(.12) * .5, .05 + i * .10)
    return y
def graben():
    y = dazu(leer(.5), rauschen(.22, 300, 1500) * bogen(.22, .7), 0); return dazu(y, stoss(180, .2, 300, 1500) * .7, .15)
def plopp(): t = zeit(.14); return np.sin(2 * np.pi * (380 + 1000 * t) * t) * np.minimum(1, t / .004) * np.exp(-t * 32)
def seite(): return dazu(rauschen(.42, 800, 3600) * bogen(.42, 1.4), plopp() * .22, .30)
# Die Insel dreht sich: ein weicher Luftzug mit zwei Zungen.
def drehen(): return dazu(dazu(rauschen(.55, 350, 1500) * bogen(.55, 1.5) * .5, zunge(note(67), .4) * .5, .05), zunge(note(72), .4) * .5, .20)
def saege():
    y = leer(1.5)
    for i in range(5): l = .20; t = zeit(l); dazu(y, rauschen(l, 700 if i % 2 else 900, 2600) * bogen(l, .7) * (.7 + .3 * np.sin(2 * np.pi * 46 * t)), i * .25)
    return dazu(y, holz() * .8, 1.27)
# Der Ofen: das Feuer faucht leise und knistert, am Schluss klingt es.
def ofen():
    y = rauschen(1.6, 130, 620) * bogen(1.6, .8) * .8
    for i in range(16): t = zeit(.02); dazu(y, rauschen(.02, 1200, 5000) * np.exp(-t * 180) * zufall.uniform(.2, .6), zufall.uniform(.1, 1.3))
    return dazu(y, zunge(note(79), .3) * .5, 1.28)
def tropfen():
    y = leer(.6)
    for a, h in ((0, 620), (.13, 880)): t = zeit(.16); dazu(y, np.sin(2 * np.pi * (h * t + 1700 * t * t)) * np.exp(-t * 28) * np.minimum(1, t / .004), a)
    return y
# Mumpel pfeift: zwei runde Töne, wie auf einer kleinen Flöte.
def pfiff():
    y = leer(.6)
    for a, h, l in ((0, 1080, .17), (.20, 1440, .30)): t = zeit(l); dazu(y, np.sin(2 * np.pi * h * t + .5 * np.sin(2 * np.pi * 6 * t)) * bogen(l, .5) + .04 * rauschen(l, 1000, 4000) * bogen(l), a)
    return y
def quiek(): t = zeit(.22); return np.sin(2 * np.pi * (620 * t + 1500 * t * t)) * bogen(.22, .7) + .25 * np.sin(4 * np.pi * (620 * t + 1500 * t * t)) * bogen(.22, .7)
def freude():
    y = leer(2.4)
    for a, n in ((0, 67), (.12, 72), (.24, 76), (.36, 79), (.56, 84), (.56, 76)): dazu(y, zunge(note(n), 1.5), a)
    return y
def hm(): return dazu(dazu(leer(.8), zunge(note(67), .5), 0), zunge(note(64), .6) * .9, .18)

teile = {"stein": (stein(), .34), "holz": (holz(), .34), "weich": (weich(), .36), "glas": (glas(), .20), "platsch": (platsch(), .22), "graben": (graben(), .28), "plopp": (plopp(), .30), "seite": (seite(), .20), "drehen": (drehen(), .22),
         "saege": (saege(), .20), "ofen": (ofen(), .26), "tropfen": (tropfen(), .28), "pfiff": (pfiff(), .20), "quiek": (quiek(), .20), "freude": (freude(), .34), "hm": (hm(), .26)}
# Fünf Stufen, die in jeder Reihenfolge zusammenpassen: Ein Turm wird zur kleinen Melodie.
for i, n in enumerate((60, 62, 64, 67, 69)): teile[f"stufe{i + 1}"] = (zunge(note(n)), .16)
for name, (y, laut) in teile.items():
    y = y / np.abs(y).max() * laut; y = y * np.minimum(1, np.arange(y.size)[::-1] / (RATE * .03)) * np.minimum(1, np.arange(y.size) / (RATE * .002))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-ar", str(RATE), "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1", f"{sys.argv[1]}/wuerfel_{name}.ogg"],
        input=(y * 32767).astype("<i2").tobytes(), check=True)
