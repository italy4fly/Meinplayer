"""Was die Spieltests gemeinsam haben: unabhängige Schritte, Spielstände lesen, Spielzeit setzen, Prüfungen nach jedem Spiel, und das wilde Tippen nach Zufallszahlen.
Nur zum Einbinden. Von aussen kommen SPIELE_MINUTEN (wildes Spielen im ganzen Lauf), SPIELE_ZAHL (Anfang der Zufallszahlen) und SPIELE_ENDE (nach so vielen Minuten beginnt kein neuer Schritt mehr)."""
import json, random, shlex, traceback
from handgriffe import *

TV = os.path.basename(APK).startswith("tv")
FOLD = os.path.basename(APK).startswith("fold")
PKG = "app.meinplayer.tv" if TV else "app.meinplayer"
MINUTES, SEED, LAST = (int(os.environ.get(k) or v) for k, v in (("SPIELE_MINUTEN", 3), ("SPIELE_ZAHL", 1), ("SPIELE_ENDE", 50)))
BEGAN = time.time()
GAMES = {"Klotzhafen": "klotzhafen", "Heldenkino": "heldenkino", "Inselretter": "inselretter", "Würfelwelt": "wuerfelwelt", "Sternenreise": "sternenreise"}
ASLEEP = {"Klotzhafen": "Der Hafen schläft.", "Heldenkino": "Die Helden schlafen.", "Inselretter": "Die Inseln schlafen.", "Würfelwelt": "Die Würfelwelt schläft.", "Sternenreise": "Die Rakete schläft."}
SOON = {"Klotzhafen": "Bald ist Feierabend im Hafen", "Heldenkino": "Bald ist Feierabend im Heldenkino", "Inselretter": "Bald ist Feierabend auf den Inseln", "Würfelwelt": "Bald ist Feierabend in der Würfelwelt", "Sternenreise": "Bald ist Feierabend auf der Sternenreise"}

# --- Schritte: Was nicht klappt, erklärt sich selbst und hält das Nächste nicht auf. ---

BAD, NOTES, KNOWN = [], [], set()
def note(text): NOTES.append(text); print("NICHT GEPRÜFT:", text, flush=True)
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

def step(what, act, repair=None):
    """Führt [act] aus. Danach geht es in jedem Fall weiter; [repair] stellt nach einem Fehler einen bekannten Ort her. Antwortet der Emulator nicht mehr, hat alles Weitere keinen Sinn."""
    at = time.time(); print(f"\n=== {what} (Minute {(at - BEGAN) / 60:.0f})", flush=True)
    if at - BEGAN > LAST * 60: BAD.append(f"{what}: nicht mehr drangekommen, die {LAST} Minuten sind um"); return False
    try: act(); print(f"=== gut: {what}, {time.time() - at:.0f} s", flush=True); return True
    except (SystemExit, Exception) as e:
        BAD.append(f"{what}: {str(e) or type(e).__name__}"[:400]); explain(what, e)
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
    files = sorted(f for f in os.listdir(OUT) if f.startswith(key + "-") and f.endswith(".png") and os.path.getsize(f"{OUT}/{f}") > 100)[:24]
    if not files: return
    cells = "".join(f"[{i}]scale=420:420:force_original_aspect_ratio=decrease,pad=424:424:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p[v{i}];" for i in range(len(files)))
    wide = min(4, len(files)); high = -(-len(files) // wide); to = f"{OUT}/bogen-{key}.jpg"
    graph = cells + "".join(f"[v{i}]" for i in range(len(files))) + f"concat=n={len(files)}:v=1:a=0,tile={wide}x{high}"
    subprocess.run(["ffmpeg", "-v", "error", "-y", *(a for f in files for a in ("-i", f"{OUT}/{f}")), "-filter_complex", graph, "-frames:v", "1", "-q:v", "6", to], check=True, timeout=120)
    print("Auf dem Bogen:", *files); print(f"BILD bogen-{key} {base64.b64encode(open(to, 'rb').read()).decode()}", flush=True)

# --- Dateien der App ---

ROOT = []
def inside(cmd):
    """Der Emulator lässt uns an die Dateien der App. Ohne su versucht es adb selbst."""
    if not ROOT:
        if "uid=0" in shell("su 0 id"): ROOT.append("su")
        else: print("Ohne su versucht es adb selbst:", adb("root").strip()); time.sleep(3); adb("wait-for-device"); ROOT.append("adb" if "uid=0" in shell("id") else "nichts")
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
def box(n): return list(map(int, re.findall(r"-?\d+", n["bounds"])))
def size(): return tuple(map(int, re.findall(r"(\d+)x(\d+)", shell("dumpsys window displays | grep -m1 -o 'cur=[0-9x]*'"))[-1]))
def press_all(*names, pause=.8):
    """Mehrere Knöpfe derselben Seite nacheinander: ein Blick genügt, solange sie stehen bleiben."""
    at = until("zu sehen: " + ", ".join(dict.fromkeys(names)), lambda: d if set(names) <= (d := named()).keys() else None)
    for n in names: tap_node(at[n]); time.sleep(pause)
def see(*names, secs=40): until("zu sehen: " + ", ".join(names), lambda: set(names) <= named().keys(), secs)
def told(what="Erzählerin spricht"): return adb("logcat", "-d", "-s", "MeinPlayer").count(what)
def hush(what, secs=3):
    """Spätestens [secs] Sekunden nach dem Hinausgehen ist nichts mehr zu hören."""
    time.sleep(secs); loud = sounding() and (time.sleep(.7) or sounding())
    assert not loud, f"{what}: nach {secs} Sekunden ist noch etwas zu hören: " + " ".join(l.strip()[:160] for l in playbacks() if "state:started" in l)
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
    m = re.search(r"TOTAL(?: PSS)?:\s+(\d+)", shell(f"dumpsys meminfo {PKG}")); return int(m[1]) // 1024 if m else 0
def weigh(what):
    mb = memory(); print(f"SPEICHER {what}: {mb} MB", flush=True); assert mb < 900, f"{what}: {mb} MB sind zu viel"; return mb
def discreet(title):
    """Weder der Name des Kindes noch ein Spielstand gehören ins Protokoll."""
    log = adb("logcat", "-d", "-s", "MeinPlayer"); own = [l for l in save(title).split("\n")[1:] if len(l) > 24]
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
    """Tippt [minutes] Minuten lang herum. Geht das Kind dabei aus dem Spiel hinaus, öffnet [reopen] es wieder. Dieselbe Zahl ergibt dieselben Ereignisse."""
    rng = random.Random(f"{SEED}/{title}/{salt}"); end = time.time() + minutes * 60; me, blocks, out, last = pid(), 0, 0, []
    print(f"Wild in {title}: Zahl {SEED}/{title}/{salt}, {minutes:.1f} Minuten", flush=True); shell(f"dumpsys gfxinfo {PKG} reset"); began = time.time()
    with open(f"{OUT}/wild-{GAMES[title]}-{salt}.txt", "a") as log:
        while time.time() < end:
            if not front(title):
                healthy(me); out += 1; assert out <= 30, f"{title} geht ständig zu"
                if not outside(): print("Weder Spiel noch App vorn:", *resumed()); open_front()
                reopen(); continue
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
