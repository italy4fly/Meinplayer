"""Nimmt Sätze mit der Erzählstimme auf: aufnehmen.py <Sätze, einer je Zeile> <Ordner> [Teil] [Teile] [Modell]
Umgebung: FERTIG=<Ordner mit Aufnahmen, die es schon gibt>, FRIST=<Minuten, nach denen kein neuer Satz mehr beginnt>"""
import json, os, subprocess, sys, time
import numpy as np
from sprache import aussprache, aehnlich, offen, schluessel, sprich

HIER = os.path.dirname(os.path.abspath(__file__))
VORLAGE = "Hallo! Schön, dass du da bist. Das kleine Schaf ist traurig. Mia nimmt das Schaf in den Arm. Das tut gut."

LANGSAM = 60

def gehoert(ohr, ton, rate):
    # Die Spracherkennung will 16 kHz.
    n = int(len(ton) * 16000 / rate); klein = np.interp(np.linspace(0, len(ton) - 1, n), np.arange(len(ton)), ton).astype("f4")
    return " ".join(s.text for s in ohr.transcribe(klein, language="de", beam_size=3)[0]).strip()

def beschneiden(ton, rate):
    laut = np.where(np.abs(ton) > 0.012)[0]
    if not len(laut): return ton
    return ton[max(0, laut[0] - rate // 20):laut[-1] + rate // 6]

def hoehe(ton, rate):
    """Mittlere Tonhöhe; daran fällt auf, wenn ein Satz plötzlich nach jemand anderem klingt."""
    f = []; n = rate // 25
    for i in range(0, len(ton) - 2 * n, n):
        x = ton[i:i + 2 * n]; x = x - x.mean()
        if np.sqrt((x * x).mean()) < .02: continue
        k = np.correlate(x, x, "full")[len(x) - 1:]; a, b = rate // 420, rate // 110; j = a + int(np.argmax(k[a:b]))
        if k[j] > .5 * k[0]: f.append(rate / j)
    return float(np.median(f)) if f else 0.0

def main():
    # Die Pakete sind gross; so lassen sich die übrigen Funktionen auch ohne sie prüfen.
    import soundfile as sf, torch
    from faster_whisper import WhisperModel
    from qwen_tts import Qwen3TTSModel
    saetze = [z.strip() for z in open(sys.argv[1], encoding="utf-8") if z.strip()]; worte = aussprache()
    ziel = sys.argv[2]; teil = int(sys.argv[3]) if len(sys.argv) > 3 else 0; teile = int(sys.argv[4]) if len(sys.argv) > 4 else 1
    name = sys.argv[5] if len(sys.argv) > 5 else "Qwen/Qwen3-TTS-12Hz-1.7B-Base"
    os.makedirs(ziel, exist_ok=True); start = time.time(); frist = float(os.environ.get("FRIST", "inf")) * 60
    # Wer lokal weitermacht, behält auch die Noten der früheren Sätze.
    alt = f"{ziel}/liste-{teil}.json"; liste = json.load(open(alt, encoding="utf-8")) if os.path.exists(alt) else []
    def notieren(): json.dump(liste, open(alt, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    dran = offen(saetze, os.environ.get("FERTIG"), teil, teile); print(f"{len(dran)} Sätze in diesem Teil", flush=True); notieren()
    # Ohne Arbeit braucht es auch das grosse Modell nicht.
    if not dran: return
    m = Qwen3TTSModel.from_pretrained(name, device_map="cpu", dtype=torch.bfloat16, attn_implementation="sdpa")
    ton, rate = sf.read(f"{HIER}/erzaehlerin.flac", dtype="float32")
    vorlage = m.create_voice_clone_prompt(ref_audio=(ton, rate), ref_text=VORLAGE)
    ohr = WhisperModel("small", device="cpu", compute_type="int8"); mitte = hoehe(ton, rate)
    print(f"bereit nach {time.time() - start:.0f} s, Tonhöhe der Vorlage {mitte:.0f} Hz", flush=True)
    dauer = []
    for satz in dran:
        # Manche der geliehenen Rechner brauchen zehn Minuten für einen Satz statt zehn Sekunden. Dann ist ein neuer Lauf schneller.
        if len(dauer) >= 4 and sum(dauer) / len(dauer) > LANGSAM: print("Dieser Rechner ist zu langsam, der Rest kommt beim nächsten Mal", flush=True); break
        if time.time() - start > frist: print("Die Zeit ist um, der Rest kommt beim nächsten Mal", flush=True); break
        datei = f"{ziel}/{schluessel(satz)}.ogg"
        if os.path.exists(datei): continue
        bester = None; gesprochen = sprich(satz, worte); soll = worte[satz][0] if satz in worte else satz
        for versuch in range(4):
            torch.manual_seed(100 + versuch); a = time.time()
            w, r = m.generate_voice_clone(text=gesprochen, language="German", voice_clone_prompt=vorlage, max_new_tokens=60 + 3 * len(soll))
            dauer.append(time.time() - a)
            if not len(w[0]): continue
            w = beschneiden(np.asarray(w[0], "f4"), r); text = gehoert(ohr, w, r); h = hoehe(w, r)
            gleich = aehnlich(soll, text, worte); tempo = len(w) / r / max(8, len(soll))
            # Verständlich, nicht gehetzt und nicht gedehnt, und in der Stimmlage der Erzählerin.
            note = gleich - (0 if .04 < tempo < .13 else .2) - (0 if .8 < h / mitte < 1.25 else .1)
            # Mehr als zehn Sekunden kann die App nicht halten, der Schluss fehlte.
            if len(w) / r > 10: note -= .5
            if bester is None or note > bester[0]: bester = (note, w, r, text, h, versuch)
            print(f"{note:.2f} {len(w) / r:.1f}s in {time.time() - a:.0f}s {h:.0f}Hz | {satz} | {text}", flush=True)
            if note > .93: break
        # Ein Satz, zu dem das Modell schweigt, hält die übrigen nicht auf.
        if bester is None: print(f"nichts gehört: {satz}", flush=True); continue
        note, w, r, text, h, versuch = bester
        wav = f"{ziel}/teil-{teil}.wav"; halb = f"{ziel}/teil-{teil}.halb"; sf.write(wav, w, r)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", wav, "-af", "loudnorm=I=-18:TP=-2,aresample=48000", "-c:a", "libopus", "-b:a", "32k", "-f", "ogg", halb], check=True); os.remove(wav)
        # Erst fertig bekommt die Aufnahme ihren Namen: Bricht der Rechner mittendrin ab, bleibt kein halber Satz liegen.
        os.replace(halb, datei)
        liste.append(dict(satz=satz, datei=os.path.basename(datei), note=round(note, 3), gehoert=text, hz=round(h), sekunden=round(len(w) / r, 2)))
        # Nach jedem Satz: Bricht der Rechner ab, ist nichts verloren.
        notieren()

if __name__ == "__main__": main()
