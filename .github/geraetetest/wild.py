"""Was die Spieltests gemeinsam haben: unabhängige Schritte, Spielstände lesen, Spielzeit setzen, Prüfungen nach jedem Spiel, und das wilde Tippen nach Zufallszahlen.
Nur zum Einbinden. Von aussen kommen SPIELE_MINUTEN (wildes Spielen je Spiel), SPIELE_ZAHL (Anfang der Zufallszahlen), SPIELE_ENDE (bis dahin muss der letzte Schritt fertig sein, in Minuten) und SPIELE_ABEND (nur der Abend). Nach einem Push fällt fünfmal auf und zu weg."""
import json, random, shlex, threading, traceback
from handgriffe import *

TV = os.path.basename(APK).startswith("tv")
FOLD = os.path.basename(APK).startswith("fold")
PKG = "app.meinplayer.tv" if TV else "app.meinplayer"
MINUTES, SEED, LAST = (int(os.environ.get(k) or v) for k, v in (("SPIELE_MINUTEN", 3), ("SPIELE_ZAHL", 1), ("SPIELE_ENDE", 50)))
BEGAN = time.time()
EVENING = os.environ.get("SPIELE_ABEND") == "ja"
BY_HAND = os.environ.get("GITHUB_EVENT_NAME") != "push"
GAMES = {"Klotzhafen": "klotzhafen", "Heldenkino": "heldenkino", "Inselretter": "inselretter", "Würfelwelt": "wuerfelwelt", "Sternenreise": "sternenreise"}
ASLEEP = {"Klotzhafen": "Der Hafen schläft.", "Heldenkino": "Die Helden schlafen.", "Inselretter": "Die Inseln schlafen.", "Würfelwelt": "Die Würfelwelt schläft.", "Sternenreise": "Die Rakete schläft."}
SOON = {"Klotzhafen": "Bald ist Feierabend im Hafen", "Heldenkino": "Bald ist Feierabend im Heldenkino", "Inselretter": "Bald ist Feierabend auf den Inseln", "Würfelwelt": "Bald ist Feierabend in der Würfelwelt", "Sternenreise": "Bald ist Feierabend auf der Sternenreise"}

# --- Schritte: Was nicht klappt, erklärt sich selbst und hält das Nächste nicht auf. ---

BAD, NOTES, KNOWN = [], [], set()
def note(text):
    if text not in NOTES: NOTES.append(text); print("NICHT GEPRÜFT:", text, flush=True)
def texts(nodes=None): return sorted({v for n in (screen() if nodes is None else nodes) for v in (n.get("text"), n.get("content-desc")) if v})
def resumed(): return [l.strip() for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l]
def explain(what, error):
    """Erwartet, gesehen, Bild, Protokoll: alles, was man sonst auf dem Gerät nachschauen würde."""
    n = len(BAD); print(f"--- FEHLER {n}: {what}\n{str(error)[:1500]}", flush=True)
    if not isinstance(error, SystemExit): print("".join(traceback.format_exception(error)[-4:])[-1800:])
    for name, look in (("Vorn", lambda: "\n".join(resumed())), ("Zu lesen", lambda: " | ".join(texts())[:3000]), ("App", lambda: adb("logcat", "-d", "-v", "time", "-s", "MeinPlayer", "AndroidRuntime:E")[-2500:]),
                       ("System", lambda: "\n".join(l for l in adb("logcat", "-d", "-v", "time", "-b", "events", "-s", "am_crash", "am_anr", "am_proc_died", "am_kill", "wm_finish_activity").splitlines() if "app.meinplayer" in l)[-1500:]),
                       ("Webansicht", lambda: adb("logcat", "-d", "-v", "time", "-s", "chromium", "cr_*", "WebViewFactory")[-1500:] if "Sternenreise" in what else "")):
        try: seen = look()
        except (SystemExit, Exception) as e: seen = f"(nicht zu bekommen: {e})"
        if seen: print(f"{name}: {seen}", flush=True)
    try: shot(f"fehler-{n}")
    except (SystemExit, Exception) as e: print("Kein Bild:", e)

def crashed(where):
    """Ein Absturz gehört in den Schritt, in dem er geschah, auch wenn dieser schon aus einem anderen Grund gescheitert ist. Sonst fände ihn erst ein späterer und hielte ihn für seinen eigenen."""
    try: new = troubles()
    except (SystemExit, Exception) as e: print("Nach Abstürzen liess sich nicht schauen:", e, flush=True); return
    if new: BAD.append(f"{where}: abgestürzt oder hängen geblieben: {new[0][:250]}"); print(f"--- ABSTURZ, {where}:", *new[:12], sep="\n", flush=True)

def step(what, act, repair=None, need=6):
    """Führt [act] aus; ein Absturz dabei ist immer ein Fehler. Danach geht es in jedem Fall weiter; [repair] stellt nach einem Fehler einen bekannten Ort her. [need] sind die Minuten, die es höchstens dauern soll: Was nicht mehr ganz hineinpasst, beginnt gar nicht erst, sonst bräche GitHub den Lauf ab und die Liste der Fehler fehlte. Antwortet der Emulator nicht mehr, hat alles Weitere keinen Sinn."""
    at = time.time(); print(f"\n=== {what} (Minute {(at - BEGAN) / 60:.0f})", flush=True)
    if at - BEGAN + need * 60 > LAST * 60: BAD.append(f"{what}: nicht mehr drangekommen, es braucht bis zu {need} Minuten, und nach {LAST} ist Schluss"); print("Keine Zeit mehr dafür", flush=True); return False
    crashed(f"Noch vor „{what}“")
    try: act(); healthy(); print(f"=== gut: {what}, {time.time() - at:.0f} s", flush=True); return True
    except (SystemExit, Exception) as e:
        BAD.append(f"{what}: {str(e) or type(e).__name__}"[:400]); explain(what, e); crashed(what)
        if "antwortet nicht mehr" in str(e): finish()
        if repair:
            try: repair()
            except (SystemExit, Exception) as again:
                print("Auch das Aufräumen ging nicht:", again, flush=True)
                if "antwortet nicht mehr" in str(again): finish()
        return False

def finish():
    """Der letzte Blick: Kontaktbogen, Hinweise, alle Fehler auf einmal."""
    for key in GAMES.values():
        try: sheet(key)
        except Exception as e: print("Kein Bogen:", key, e)
    print(f"\nZahl für den Zufall: {SEED}, {(time.time() - BEGAN) / 60:.0f} Minuten"); [print("NICHT GEPRÜFT:", n) for n in NOTES]
    if BAD: print(f"{len(BAD)} SCHRITTE MIT FEHLER:", *BAD, sep="\n  - ", flush=True); sys.exit(1)
    print("ALLES OK", flush=True); sys.exit(0)

def sheet(key):
    """Alle Bilder eines Spiels auf einem Bogen, zum schnellen Durchsehen."""
    bogen(key, pictures(key)[:24])
def pictures(key): return sorted(f for f in os.listdir(OUT) if f.startswith(key + "-") and f.endswith(".png") and os.path.getsize(f"{OUT}/{f}") > 100)
def bogen(key, files):
    if not files: return
    cells = "".join(f"[{i}]scale=420:420:force_original_aspect_ratio=decrease,pad=424:424:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p[v{i}];" for i in range(len(files)))
    wide = min(4, len(files)); high = -(-len(files) // wide); to = f"{OUT}/bogen-{key}.jpg"
    graph = cells + "".join(f"[v{i}]" for i in range(len(files))) + f"concat=n={len(files)}:v=1:a=0,tile={wide}x{high}"
    subprocess.run(["ffmpeg", "-v", "error", "-y", *(a for f in files for a in ("-i", f"{OUT}/{f}")), "-filter_complex", graph, "-frames:v", "1", "-q:v", "6", to], check=True, timeout=120)
    print("Auf dem Bogen:", *files); print(f"BILD bogen-{key} {base64.b64encode(open(to, 'rb').read()).decode()}", flush=True)

class Photos:
    """Nimmt nebenher etwa alle acht Sekunden ein Bild auf, bis [enough] kommt. Scheitert der Block vorher, stehen alle auf Bogen im Protokoll, dazu jeder Blick mit Beginn und Dauer: So ist zu unterscheiden, ob die App etwas nicht gezeigt oder ob der Test es nicht gelesen hat."""
    def __init__(self, key, every=8): self.key, self.every, self.looks, self.on = key, every, [], True
    def __enter__(self): self.began = time.time(); self.hand = threading.Thread(target=self.run, daemon=True); self.hand.start(); return self
    def run(self):
        while self.on:
            at = time.time()
            try: snap(f"{self.key}-{at - self.began:04.0f}s")
            except (SystemExit, Exception) as e: print("Kein Bild nebenher:", e, flush=True)
            while self.on and time.time() < at + self.every: time.sleep(.2)
    def look(self):
        """Wie screen(), und es merkt sich, wann und wie lange."""
        at = time.time(); nodes = screen(); self.looks.append((at - self.began, time.time() - at, len(nodes))); return nodes
    def enough(self): self.on = False; self.hand.join(30)
    def __exit__(self, kind, *_):
        missed = self.on and kind is not None; self.enough(); files = pictures(self.key)
        if missed:
            blank = [d for _, d, n in self.looks if not n]
            print(f"{len(self.looks)} Blicke, davon {len(blank)} misslungen, der längste {max((d for _, d, _ in self.looks), default=0):.1f} s. Sekunde+Dauer:", " ".join(f"{a:.0f}+{d:.1f}" + ("" if n else "LEER") for a, d, n in self.looks)[:6000], flush=True)
            for i in range(0, len(files), 24):
                try: bogen(f"{self.key}-{i // 24 + 1}", files[i:i + 24])
                except Exception as e: print("Kein Bogen:", e)
        for f in files: os.remove(f"{OUT}/{f}")

# --- Dateien der App ---

ROOT = []
def inside(cmd):
    """Der Emulator lässt uns an die Dateien der App. Ohne su versucht es adb selbst. Nur das Bild für den Fernseher erlaubt beides nicht („adbd cannot run as root in production builds“): Dort prüft test_spiele_tv.py, was zu sehen und zu hören ist."""
    if not ROOT:
        if "uid=0" in shell("su 0 id"): ROOT.append("su")
        else: print("Ohne su versucht es adb selbst:", adb("root").strip()); time.sleep(3); adb("wait-for-device"); ROOT.append("adb" if "uid=0" in shell("id") else "nichts")
    if ROOT[0] == "nichts": raise AssertionError("Dieser Emulator gibt keinen Zugriff auf die Dateien der App, das braucht ein Bild ohne Play Store (google_apis)")
    return shell(f"su 0 sh -c {shlex.quote(cmd)}" if ROOT[0] == "su" else cmd)
HOME = f"/data/data/{PKG}/files/spielen"
def save(title):
    """Der Spielstand, wie ihn das Spiel zuletzt abgelegt hat; leer, solange es keinen gibt."""
    t = inside(f"cat {HOME}/{GAMES[title]}-*.txt"); return t if t.startswith(GAMES[title]) else ""
def lines(title, kind): return [l.split(":", 1)[1].strip() for l in save(title).split("\n") if l.startswith(kind + ":")]
def line(title, kind): return (lines(title, kind) or [""])[0]
def stored(what, probe, secs=20):
    """Gespeichert wird nach jeder Handlung, aber im Hintergrund."""
    end = time.time() + secs
    while time.time() < end:
        r = probe()
        if r: print("ok  ", what, flush=True); return r
        time.sleep(.5)
    raise AssertionError(f"Im Spielstand fehlt: {what}")
def checked(title):
    """Lesbar und klein: Die Datei fängt mit dem Namen des Spiels an und hat unter einem Megabyte."""
    t = stored(f"Spielstand von {title}", lambda: save(title)); assert len(t.encode()) < 1_000_000, f"{len(t)} Zeichen sind zu viel"; return t

def edit_time(book, **changes):
    """Setzt bei allen Kindern die Spielzeit; None löscht einen Eintrag. Reine Rechnung."""
    for kid in book.get("kids", {}).values():
        for k, v in changes.items():
            if callable(v): v = v(kid)
            if v is None: kid.pop(k, None)
            else: kid[k] = v
    return book
def set_time(**changes):
    """Nur bei geschlossener App, sonst überschreibt sie es gleich wieder. Den Eintrag gibt es, sobald einmal ein Spiel offen war."""
    shell(f"am force-stop {PKG}"); time.sleep(1); text = inside(f"cat {HOME}/zeit.json")
    try: book = json.loads(text)
    except ValueError: raise AssertionError("Die Spielzeit ist nicht zu lesen: " + text[:300])
    assert book.get("kids"), "Für das Kind gibt es noch keine Spielzeit: " + text[:300]
    data = base64.b64encode(json.dumps(edit_time(book, **changes), ensure_ascii=False, separators=(",", ":")).encode()).decode()
    inside(f"echo {data} | base64 -d > {HOME}/zeit.json"); print("Spielzeit:", inside(f"cat {HOME}/zeit.json")[:400], flush=True)
def unlimited(): set_time(limit=1440, said=False, cap=None)
def nearly_over(secs=185): set_time(limit=1440, said=False, ten=None, cap=lambda kid: kid.get("used", 0) + secs * 1000)

# --- Was vorn liegt ---

def activity(title): return {"Würfelwelt": "Wuerfelwelt"}.get(title, title) + "Activity"
def front(title): return any(activity(title) in l for l in resumed())
def outside(): return any(("MainActivity" in l or "TvActivity" in l) and "app.meinplayer" in l for l in resumed())
def count_pages(dump, title): return len(re.findall(r"^\s*\* Hist\s+#\d+: .*" + activity(title), dump, re.M))
def pages(title): return count_pages(shell("dumpsys activity activities"), title)
def pid(): return shell(f"pidof {PKG}").strip()
def wait(n): steps(n, PKG)
def named(nodes=None):
    """Alles mit Namen auf dem Bildschirm."""
    return {(n.get("content-desc") or n.get("text")): n for n in (screen() if nodes is None else nodes) if n.get("content-desc") or n.get("text")}
def sight(secs=40):
    """Ein Blick, auf dem wirklich etwas steht. Dass etwas fehlt, beweist nur so einer: Auf einem misslungenen fehlt alles."""
    end = time.time() + secs
    while not (seen := named()): assert time.time() < end, f"Der Bildschirm war {secs} Sekunden lang nicht zu lesen"; time.sleep(.3)
    return seen
def box(n): return list(map(int, re.findall(r"-?\d+", n["bounds"])))
def size(): return tuple(map(int, re.findall(r"(\d+)x(\d+)", shell("dumpsys window displays | grep -m1 -o 'cur=[0-9x]*'"))[-1]))
def press_all(*names, pause=.8):
    """Mehrere Knöpfe derselben Seite nacheinander: ein Blick genügt, solange sie stehen bleiben."""
    at = until("zu sehen: " + ", ".join(dict.fromkeys(names)), lambda: d if set(names) <= (d := named()).keys() else None)
    for n in names: tap_node(at[n]); time.sleep(pause)
def see(*names, secs=40): until("zu sehen: " + ", ".join(names), lambda: set(names) <= named().keys(), secs)
def on_cards():
    """Die Seite „Spielen“ liegt vorn. Sie merkt sich, wie weit unten man war: Zu sehen sein muss darum irgendeine Karte, nicht die erste."""
    return outside() and bool(GAMES.keys() & named().keys())
def double(at):
    """Zwei Tipps im Abstand einer Fünftelsekunde. Nacheinander aufgerufen lägen auf einem langsamen Gerät eine ganze dazwischen, denn so lange startet „input“."""
    shell(f"input tap {at} & sleep 0.2; input tap {at}; wait")
def scroll_to(text, exact=True, secs=150):
    """Wie in handgriffe.py, nur mit den Massen des gedrehten Bildschirms: „wm size“ nennt immer die des aufrechten, und der Finger begänne am quer liegenden Tablet unter dem Rand. Am Ende der Seite geht es in die andere Richtung weiter."""
    stuck = last = None; up = False; began, seen = time.time(), []
    def probe():
        nonlocal stuck, last, up
        w, h = size(); nodes = screen(); n = next((n for n in reversed(nodes) for v in (n.get("text"), n.get("content-desc")) if v and ((v == text) if exact else (text in v))), None)
        seen.append(f"{time.time() - began:.0f} s: {n.get('bounds') if n is not None else 'nicht da'} von {w}x{h}")
        if n is not None:
            # Oben und unten laufen Listen unter den Leisten durch. Bewegt es sich nicht mehr, ist die Seite zu Ende.
            _, y1, _, y2 = box(n); middle = (y1 + y2) / 2
            if h * .14 < middle < h * .76 or n.get("bounds") == stuck: return True
            stuck = n.get("bounds"); up = middle < h * .5
        else:
            view = [n.get("bounds") for n in nodes]
            if view == last: up = not up
            last = view
        a, b = (40, 70) if up else (70, 40); shell(f"input swipe {w // 2} {h * a // 100} {w // 2} {h * b // 100} 600")
    try: until(f"„{text}“ hervorgeholt", probe, secs)
    except SystemExit: print(f"Wo „{text}“ bei jedem Blick stand:", *seen, sep="\n  ", flush=True); raise
def sign_in():
    """Auch das mit den Massen des gedrehten Bildschirms: Auf einem niedrigen liegt der Knopf unter der Tastatur, dann hochwischen wie von Hand."""
    def probe():
        if find("Anmelden"): return True
        w, h = size(); shell(f"input swipe {w // 2} {h * 45 // 100} {w // 2} {h * 20 // 100} 500")
    until("Knopf zum Anmelden", probe); time.sleep(1); tap("Anmelden")

# --- Was zu hören ist ---

def tracks():
    """Tonspuren unserer App, die das System gerade mischt. Die Spiele laufen über SoundPool, und den führt „dumpsys audio“ immer als „idle“, auch mitten im Satz; sounding() taugt darum nur fürs Radio."""
    out = shell(f"pidof {PKG}; dumpsys media.audio_flinger").splitlines(); ours = out[0].split() if out and re.fullmatch(r"[\d ]+", out[0].strip()) else []
    return [l.strip()[:200] for l in out[1:] if (m := re.search(r"\byes\s+(\d+)", l)) and m[1] in ours]
class Listen:
    """Hört im Hintergrund mit, während vorn getippt wird: Ein Satz dauert oft kürzer als ein Blick auf den Bildschirm."""
    def __enter__(self): self.heard, self.on = [], True; self.ear = threading.Thread(target=self.run, daemon=True); self.ear.start(); return self
    def run(self):
        while self.on:
            try: self.heard += tracks()
            except (SystemExit, Exception) as e: print("Mithören:", e)
            time.sleep(.1)
    def __exit__(self, *_): self.on = False; self.ear.join(30)
def audible(what, act, again=None, secs=40):
    """Die Gegenprobe zu hush(): Spricht das Spiel, dann meldet derselbe Blick auf die Tonspuren auch Ton. Sonst bewiese die Stille nichts."""
    n = told()
    with Listen() as ear:
        act(); end = time.time() + secs; more = time.time() + 8
        while time.time() < end and not (told() > n and ear.heard):
            if again and time.time() > more: again(); more = time.time() + 8
            time.sleep(.4)
    assert told() > n, f"{what}: Die Erzählerin sagt nichts"
    assert ear.heard, f"{what}: Die App meldet, dass die Erzählerin spricht, aber Android mischt keine Tonspur der App. Entweder ist wirklich nichts zu hören, oder die Prüfungen auf Stille beweisen auf diesem Gerät nichts.\n" + "\n".join(l for l in shell("dumpsys media.audio_flinger").splitlines() if "Tracks" in l or re.search(r"\byes\b", l))[:1500]
    print(f"ok   {what}: zu hören, {ear.heard[0]}", flush=True)
SAID = {}
def told(what="Erzählerin spricht"):
    """Wie oft das im Protokoll stand. Auf dem Fold fallen alte Zeilen schon nach drei Minuten heraus, und eine Zahl, die dabei kleiner wird, sähe aus wie ein neuer Satz. Darum bleibt jede einmal gelesene Zeile gezählt."""
    SAID.update(dict.fromkeys(adb("logcat", "-d", "-v", "threadtime", "-s", "MeinPlayer").splitlines())); return sum(what in l for l in SAID)
def hush(what, secs=3):
    """Spätestens [secs] Sekunden nach dem Hinausgehen ist nichts mehr zu hören, und es fängt auch niemand neu an zu sprechen."""
    time.sleep(secs); said = told(); loud = (tracks() or sounding()) and (time.sleep(.7) or tracks() or sounding())
    assert not loud, f"{what}: nach {secs} Sekunden ist noch etwas zu hören: " + " | ".join(tracks() + [l.strip()[:160] for l in playbacks() if "state:started" in l])
    time.sleep(1.5); late, n = tracks(), told(); assert not late and n == said, f"{what}: Erst war es still, dann spricht doch wieder jemand. Sätze vorher {said}, jetzt {n}. " + " | ".join(late)
    print(f"ok   {what}: still", flush=True)

# --- Nach jedem Spiel ---

def troubles():
    """Neue Abstürze und Hänger seit dem letzten Mal."""
    found = crashes() + [l for l in adb("logcat", "-d", "-b", "events", "-s", "am_crash", "am_anr").splitlines() if "app.meinplayer" in l]
    new = [l for l in found if l not in KNOWN]; KNOWN.update(new); return new
def healthy(me=None):
    bad = troubles(); assert not bad, "Abgestürzt oder hängen geblieben:\n" + "\n".join(bad[:12])
    if me: assert pid() == me, f"Die App hat neu begonnen: Prozess {me}, jetzt {pid() or 'keiner'}"
def memory():
    out = shell(f"dumpsys meminfo {PKG}"); m = re.search(r"TOTAL(?: PSS)?:\s+(\d+)", out); assert m and int(m[1]) >= 1024, f"Der Speicher liess sich nicht messen, Prozess „{pid()}“: {out[:300]}"; return int(m[1]) // 1024
def weigh(what):
    mb = memory(); print(f"SPEICHER {what}: {mb} MB", flush=True); assert mb < 900, f"{what}: {mb} MB sind zu viel"; return mb
def discreet(title):
    """Weder der Name des Kindes noch ein Spielstand gehören ins Protokoll."""
    log = adb("logcat", "-d", "-s", "MeinPlayer"); own = [] if TV else [l for l in save(title).split("\n")[1:] if len(l) > 24]
    bad = [l for l in log.splitlines() if re.search(r"\bMia\b", l) or any(o in l for o in own)]; assert not bad, "Zu viel im Protokoll: " + bad[0][:200]

# --- Wildes Tippen ---

def events(rng, w, h, tv=False, n=10):
    """Die nächsten [n] Ereignisse als Name und Befehl. Der Rand bleibt frei, dort gehören die Wischer dem System."""
    at = lambda: (rng.randint(w * 7 // 100, w * 93 // 100), rng.randint(h * 8 // 100, h * 92 // 100)); out = []
    for _ in range(n):
        d = rng.random()
        if tv:
            k = rng.choice(("DPAD_LEFT", "DPAD_RIGHT", "DPAD_UP", "DPAD_DOWN")) if d < .65 else "DPAD_CENTER" if d < .9 else "BACK" if d < .95 else None
            out.append((k, f"input keyevent {k}") if k else ("gehalten", "input keyevent --longpress " + rng.choice(("DPAD_RIGHT", "DPAD_LEFT", "DPAD_CENTER"))))
            continue
        x, y = at()
        if d < .6: out.append((f"tippen {x} {y}", f"input tap {x} {y}"))
        elif d < .7: out.append((f"doppelt {x} {y}", f"input tap {x} {y}; input tap {x} {y}"))
        elif d < .85: a, b = at(); ms = rng.randint(80, 700); out.append((f"ziehen {x} {y} {a} {b} {ms}", f"input swipe {x} {y} {a} {b} {ms}"))
        elif d < .9: out.append((f"lange {x} {y}", f"input swipe {x} {y} {x} {y} 900"))
        elif d < .95: out.append(("zurück", "input keyevent BACK"))
        else: out.append(("ruhen", "sleep 1"))
    return out
def script(title, block):
    """Vor jedem Ereignis ein Blick: Ist das Spiel nicht mehr vorn, geht nichts mehr hinaus. Sonst tippte der Test in der App der Eltern herum."""
    look = f"dumpsys activity activities | grep ResumedActivity | grep -q {activity(title)} || {{ echo HINAUS; exit; }}"
    return "; ".join(f"{look}; {c}" for _, c in block)

def wild(title, minutes, reopen, salt=0):
    """Tippt [minutes] Minuten lang herum. Geht das Kind dabei aus dem Spiel hinaus, öffnet [reopen] es wieder. Dieselbe Zahl ergibt dieselben Ereignisse.
    Hinaus führen die Zurück-Taste und die Knöpfe zum Schliessen, auf einem schnellen Tablet bis zu dreimal in der Minute. Deutlich öfter hiesse, dass das Spiel von selbst zugeht."""
    rng = random.Random(f"{SEED}/{title}/{salt}"); end = time.time() + minutes * 60; me, blocks, out, last = pid(), 0, 0, []
    print(f"Wild in {title}: Zahl {SEED}/{title}/{salt}, {minutes:.1f} Minuten", flush=True); shell(f"dumpsys gfxinfo {PKG} reset"); began = time.time()
    old = troubles(); assert not old, f"{title} ist schon vor dem wilden Tippen abgestürzt:\n" + "\n".join(old[:12])
    with open(f"{OUT}/wild-{GAMES[title]}-{salt}.txt", "a") as log:
        while time.time() < end:
            if not front(title):
                healthy(me); out += 1; assert out <= max(30, 4 * minutes), f"{title} geht ständig zu: {out}-mal in {(time.time() - began) / 60:.0f} Minuten, nach {blocks} Blöcken"
                if not outside(): print("Weder Spiel noch App vorn:", *resumed()); open_front()
                # Zum Öffnen beginnt die App manchmal neu: Ab jetzt zählt der neue Prozess.
                reopen(); me = pid(); continue
            block = events(rng, *size(), tv=TV); blocks += 1; last = (last + [e for e, _ in block])[-30:]
            log.write(f"Block {blocks}\n" + "\n".join(f"{i} {e}: {c}" for i, (e, c) in enumerate(block)) + "\n"); log.flush()
            gone = "HINAUS" in shell(script(title, block))
            if gone: log.write("hinaus\n")
            if (bad := troubles()) or pid() != me:
                raise AssertionError(f"{title} ist beim wilden Tippen abgestürzt. Zahl {SEED}/{title}/{salt}, Block {blocks}. Zuletzt: {', '.join(last)}\n" + "\n".join(bad[:12]))
    m = re.search(r"Total frames rendered: (\d+)", shell(f"dumpsys gfxinfo {PKG}"))
    print(f"ok   {title}: {blocks} Blöcke zu 10, {out}-mal hinaus, {int(m[1]) / (time.time() - began) if m else 0:.1f} Bilder je Sekunde auf diesem Emulator", flush=True)
def open_front(): shell(f"monkey -p {PKG} -c android.intent.category.{'LEANBACK_LAUNCHER' if TV else 'LAUNCHER'} 1"); time.sleep(3)
def swing(a, b):
    """Dreht das Scharnier. Zugeklappt sperrt Android den Bildschirm manchmal von selbst: wecken und hochwischen."""
    for i in range(25): adb("emu", "sensor", "set", "hinge-angle0", str(a + (b - a) * i / 24)); time.sleep(.05)
    time.sleep(4); shell("input keyevent 224"); shell("wm dismiss-keyguard"); time.sleep(3)
