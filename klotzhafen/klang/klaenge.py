"""Erzeugt alle Töne von Klotzhafen selbst: python3 klaenge.py ZIELORDNER (braucht ffmpeg und numpy)."""
import subprocess, sys
import numpy as np

RATE = 44100
zufall = np.random.default_rng(4)
def zeit(s): return np.arange(int(s * RATE)) / RATE

# Holz klingt durch wenige, schnell verklingende Eigentöne; ein Hauch Rauschen am Anfang ist die Berührung.
def holz(hz, lang=.26, hart=.10):
    t = zeit(lang)
    y = sum(a * np.sin(2 * np.pi * hz * f * t) * np.exp(-t * d) for f, a, d in ((1, 1, 26), (2.71, .32, 48), (5.1, .10, 90)))
    return y + hart * np.convolve(zufall.standard_normal(t.size), np.ones(24) / 24, "same") * np.exp(-t * 160)

def glocke(hz, ab, lang):
    t = zeit(lang); z = np.clip(t - ab, 0, None)
    return np.where(t < ab, 0, (np.sin(2 * np.pi * hz * z) + .25 * np.sin(4 * np.pi * hz * z)) * np.minimum(1, z / .02) * np.exp(-z * 3.2))

def platsch():
    t = zeit(.9); r = np.convolve(zufall.standard_normal(t.size), np.ones(40) / 40, "same") * 3
    return r * np.minimum(1, t / .12) * np.exp(-t * 5.5) + .22 * np.sin(2 * np.pi * (300 + 160 * t) * t) * np.exp(-t * 9) * np.minimum(1, t / .05)

def heben():
    t = zeit(.2); return np.sin(2 * np.pi * (330 + 420 * t) * t) * np.sin(np.pi * t / .2) ** 1.5

# Das Meer endet genau dort, wo es anfängt, damit man die Schleife nicht hört.
def wellen(lang=9):
    n = int(lang * RATE); f = np.fft.rfftfreq(n, 1 / RATE)
    s = (zufall.standard_normal(f.size) + 1j * zufall.standard_normal(f.size)) / np.maximum(f, 60) ** .9 * np.exp(-(f / 1500) ** 2); s[f < 60] = 0
    y = np.fft.irfft(s, n); t = np.arange(n) / RATE
    return y * (.55 + .45 * np.sin(2 * np.pi * t / lang * 2) * np.sin(2 * np.pi * t / lang + .7))

teile = {"tock": (holz(392), .55), "tief": (holz(262, .34), .55), "platsch": (platsch(), .30), "heben": (heben(), .22), "klick": (holz(660, .14, .05), .30),
         "freude": (sum(glocke(h, a, 2.2) for h, a in ((392, 0), (494, .16), (587, .32), (784, .5))), .32), "wellen": (wellen(), .45)}
for name, (y, laut) in teile.items():
    y = y / np.abs(y).max() * laut
    if name != "wellen":
        ende = np.minimum(1, np.arange(y.size)[::-1] / (RATE * .02)); y = y * ende * np.minimum(1, np.arange(y.size) / (RATE * .0015))
    hz = 22050 if name == "wellen" else RATE
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-ar", str(hz), "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1", f"{sys.argv[1]}/{name}.ogg"],
        input=(y * 32767).astype("<i2").tobytes(), check=True)
