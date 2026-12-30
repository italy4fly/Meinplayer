"""Nimmt Sätze mit der Erzählstimme auf: aufnehmen.py <Sätze, einer je Zeile> <Ordner> [Teil] [Teile] [Modell]"""
import difflib, hashlib, json, os, re, subprocess, sys, time
import numpy as np, soundfile as sf, torch
from faster_whisper import WhisperModel
from qwen_tts import Qwen3TTSModel

HIER = os.path.dirname(os.path.abspath(__file__))
VORLAGE = "Hallo! Schön, dass du da bist. Das kleine Schaf ist traurig. Mia nimmt das Schaf in den Arm. Das tut gut."

def schluessel(satz): return "s" + hashlib.sha1(satz.encode()).hexdigest()[:12]
def nackt(t): return re.sub(r"[^a-zäöüß]", "", t.lower().replace("ß", "ss"))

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
    saetze = [z.strip() for z in open(sys.argv[1], encoding="utf-8") if z.strip()]
    ziel = sys.argv[2]; teil = int(sys.argv[3]) if len(sys.argv) > 3 else 0; teile = int(sys.argv[4]) if len(sys.argv) > 4 else 1
    name = sys.argv[5] if len(sys.argv) > 5 else "Qwen/Qwen3-TTS-12Hz-1.7B-Base"
    os.makedirs(ziel, exist_ok=True); start = time.time()
    m = Qwen3TTSModel.from_pretrained(name, device_map="cpu", dtype=torch.bfloat16, attn_implementation="sdpa")
    ton, rate = sf.read(f"{HIER}/erzaehlerin.flac", dtype="float32")
    vorlage = m.create_voice_clone_prompt(ref_audio=(ton, rate), ref_text=VORLAGE)
    ohr = WhisperModel("small", device="cpu", compute_type="int8"); mitte = hoehe(ton, rate)
    print(f"bereit nach {time.time() - start:.0f} s, Tonhöhe der Vorlage {mitte:.0f} Hz", flush=True); liste = []
    for satz in saetze[teil::teile]:
        datei = f"{ziel}/{schluessel(satz)}.ogg"
        if os.path.exists(datei): continue
        bester = None
        for versuch in range(4):
            torch.manual_seed(100 + versuch); a = time.time()
            w, r = m.generate_voice_clone(text=satz, language="German", voice_clone_prompt=vorlage, max_new_tokens=60 + 3 * len(satz))
            w = beschneiden(np.asarray(w[0], "f4"), r); text = gehoert(ohr, w, r); h = hoehe(w, r)
            gleich = difflib.SequenceMatcher(None, nackt(satz), nackt(text)).ratio(); tempo = len(w) / r / max(8, len(satz))
            # Verständlich, nicht gehetzt und nicht gedehnt, und in der Stimmlage der Erzählerin.
            note = gleich - (0 if .04 < tempo < .13 else .2) - (0 if .8 < h / mitte < 1.25 else .1)
            if bester is None or note > bester[0]: bester = (note, w, r, text, h, versuch)
            print(f"{note:.2f} {len(w) / r:.1f}s in {time.time() - a:.0f}s {h:.0f}Hz | {satz} | {text}", flush=True)
            if note > .93: break
        note, w, r, text, h, versuch = bester
        sf.write("/tmp/satz.wav", w, r)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "/tmp/satz.wav", "-af", "loudnorm=I=-18:TP=-2,aresample=48000", "-c:a", "libopus", "-b:a", "32k", datei], check=True)
        liste.append(dict(satz=satz, datei=os.path.basename(datei), note=round(note, 3), gehoert=text, hz=round(h), sekunden=round(len(w) / r, 2)))
    json.dump(liste, open(f"{ziel}/liste-{teil}.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)

if __name__ == "__main__": main()
