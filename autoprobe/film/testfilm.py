"""Erzeugt den eigenen Testfilm der Probe-App: python3 testfilm.py ZIEL.mp4 [EINZELBILD.jpg] (braucht ffmpeg, numpy, Pillow)."""
import subprocess, sys, tempfile, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFont

B, H, FPS, DAUER, RATE = 1280, 720, 25, 90, 48000
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
gross, mittel, klein = (ImageFont.truetype(BOLD, n) for n in (230, 54, 30))
HELL, GOLD, BLAU = (238, 242, 250), (245, 184, 75), (90, 160, 240)

# Alle 15 Sekunden ist zuerst nur links, dann nur rechts ein Ton: so hört man, ob Stereo ankommt.
def seite(t):
    s = t % 15
    return "LINKS" if 2 <= s < 3.2 else "RECHTS" if 7 <= s < 8.2 else None

def grund():
    bild = Image.new("RGB", (B, H), (14, 20, 32)); d = ImageDraw.Draw(bild)
    for x in range(0, B, 80): d.line([(x, 0), (x, H)], fill=(26, 36, 54), width=2)
    for y in range(0, H, 80): d.line([(0, y), (B, y)], fill=(26, 36, 54), width=2)
    # Rahmen am äussersten Rand zeigt, was abgeschnitten wird; der Kreis zeigt jede Verzerrung.
    d.rectangle([3, 3, B - 4, H - 4], outline=GOLD, width=6)
    d.ellipse([B/2 - 270, H/2 - 270, B/2 + 270, H/2 + 270], outline=(70, 92, 130), width=6)
    for i, c in enumerate([(200, 60, 60), (60, 170, 90), (60, 100, 210), (230, 230, 230), (120, 120, 120), (0, 0, 0)]):
        d.rectangle([40 + i * 60, 40, 100 + i * 60, 90], fill=c)
    d.text((B - 40, 42), "MeinPlayer Testfilm", font=klein, fill=HELL, anchor="ra")
    return bild

GRUND = grund()
def bild(n):
    t = n / FPS; b = GRUND.copy(); d = ImageDraw.Draw(b)
    x = 60 + (B - 120) * (0.5 - 0.5 * np.cos(2 * np.pi * t / 6))   # Ball pendelt in 6 Sekunden, Ruckeln fällt sofort auf
    d.ellipse([x - 36, 584, x + 36, 656], fill=GOLD)
    w = 2 * np.pi * (t % 1) - np.pi / 2                          # Zeiger: eine Runde pro Sekunde
    d.line([(B/2 + 225 * np.cos(w), H/2 + 225 * np.sin(w)), (B/2 + 265 * np.cos(w), H/2 + 265 * np.sin(w))], fill=GOLD, width=16)
    if t % 5 < 0.2: d.ellipse([B/2 - 262, H/2 - 262, B/2 + 262, H/2 + 262], fill=(56, 74, 108))  # Blitz genau zum Piep: Bild und Ton gleich?
    d.text((B/2, H/2), str(int(t)), font=gross, fill=HELL, anchor="mm")
    s = seite(t)
    if s: d.text((170 if s == "LINKS" else B - 190, H/2), s, font=mittel, fill=BLAU, anchor="mm")
    return b

def ton():
    t = np.arange(DAUER * RATE) / RATE; l = np.zeros_like(t); r = np.zeros_like(t)
    def klang(ab, lang, hz, kanaele, laut):
        i = slice(int(ab * RATE), int((ab + lang) * RATE)); z = t[i] - ab
        huelle = np.minimum(1, np.minimum(z, lang - z) / 0.03)    # weich ein und aus, damit nichts knackt
        for k in kanaele: k[i] += laut * huelle * np.sin(2 * np.pi * hz * z)
    for s in range(0, DAUER, 5): klang(s, 0.2, 880, (l, r), 0.16)
    for s in range(0, DAUER, 15): klang(s + 2, 1.2, 330, (l,), 0.16); klang(s + 7, 1.2, 495, (r,), 0.16)
    return (np.stack([l, r], 1) * 32767).astype("<i2").tobytes()

if len(sys.argv) > 2: bild(57).save(sys.argv[2], quality=82)
with tempfile.NamedTemporaryFile(suffix=".wav") as f:
    with wave.open(f.name, "wb") as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(RATE); w.writeframes(ton())
    p = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{B}x{H}", "-r", str(FPS), "-i", "-", "-i", f.name,
        "-c:v", "libx264", "-preset", "slow", "-crf", "21", "-profile:v", "high", "-level", "3.1", "-pix_fmt", "yuv420p", "-g", "50",
        "-vf", "scale=out_color_matrix=bt709:out_range=tv", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-c:a", "aac", "-b:a", "128k", "-map_metadata", "-1", "-movflags", "+faststart", "-t", str(DAUER), sys.argv[1]], stdin=subprocess.PIPE)
    for n in range(DAUER * FPS): p.stdin.write(bild(n).tobytes())
    p.stdin.close(); sys.exit(p.wait())
