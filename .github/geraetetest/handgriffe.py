"""Handgriffe für die Gerätetests: Was steht da, tippen, warten, fotografieren."""
import base64, os, re, socket, subprocess, sys, threading, time, urllib.request
import xml.etree.ElementTree as ET

APK, OUT, LOG = sys.argv[1:4]
os.makedirs(OUT, exist_ok=True)
VERSION = "4.9"  # die Version, die gerade geprüft wird

def adb(*a, check=False, raw=False):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=120, check=check)
    except subprocess.TimeoutExpired: raise SystemExit("FEHLT: Der Emulator antwortet nicht mehr (" + " ".join(a)[:80] + ")")
    return r.stdout if raw else r.stdout.decode(errors="replace")

def shell(cmd): return adb("shell", cmd)

def put_on(apk):
    """Installieren, notfalls darüber, und zwar wirklich: Lehnt Android ab, etwa weil die Nummer kleiner ist, steht das nur auf dem Fehlerkanal, und der Test liefe mit der alten App weiter."""
    try: r = subprocess.run(["adb", "install", "-r", apk], capture_output=True, timeout=240)
    except subprocess.TimeoutExpired: raise SystemExit(f"FEHLT: Der Emulator antwortet nicht mehr (install {apk})")
    said = (r.stdout + r.stderr).decode(errors="replace").strip(); print(f"Installieren {os.path.basename(apk)}: {' '.join(said.split())[:400]}", flush=True)
    if r.returncode or not re.search(r"^Success\s*$", said, re.M): raise SystemExit(f"FEHLT: {os.path.basename(apk)} liess sich nicht installieren: {said[:400]}")
def installed(app="app.meinplayer"):
    """Welche Version liegt wirklich auf dem Gerät? Leer, wenn die App fehlt."""
    return "".join(re.findall(r"versionName=(.*)", shell(f"dumpsys package {app}"))[:1]).strip()

BLIND = 0.0  # Sekunden, die misslungene Blicke bisher gekostet haben
class Node(dict):
    """Ein Knoten; [up] ist der, in dem er liegt."""
    up = None
def flat(root):
    """Alle Knoten in der Reihenfolge des Bildschirms."""
    out = []
    def walk(e, up):
        n = up
        if e.tag == "node": n = Node(e.attrib); n.up = up; out.append(n)
        for c in e: walk(c, n)
    walk(root, None); return out

def screen():
    """Alles auf dem Bildschirm. Misslingt das Auslesen, ist die Liste leer; das heisst nicht, dass nichts zu sehen war. Darum steht es mit seiner Dauer im Protokoll."""
    at = time.time(); answer = shell("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml 2>&1")
    xml = adb("exec-out", "cat", "/sdcard/u.xml")
    global BLIND
    try: nodes = flat(ET.fromstring(xml)) if xml.startswith("<?xml") else []
    except ET.ParseError as e: nodes = []; answer += f" {e}"
    if not nodes: BLIND += time.time() - at; print(f"Blick misslungen nach {time.time() - at:.1f} s, {len(xml)} Zeichen: {' '.join(answer.split())[:200]}", flush=True)
    elif time.time() - at > 15: print(f"Langer Blick: {time.time() - at:.0f} s", flush=True)
    return nodes

def find(text, exact=True):
    """Letzter Treffer, damit bei gleichem Wort der Reiter unten gewinnt und nicht die Überschrift."""
    for n in reversed(screen()):
        if any((v == text) if exact else (text in v) for v in (n.get("text"), n.get("content-desc"))): return n

def legible():
    """Wer nur einmal nachsieht, ob etwas da ist, braucht einen Bildschirm, der sich gerade lesen lässt. Bewegt sich noch etwas, misslingt das auf dem Fold öfter."""
    for _ in range(12):
        if nodes := screen(): return nodes
        time.sleep(1)
    return []

IN_THE_WAY = []  # Was ein Gerät ausser unserer App von sich aus zeigt, siehe tasten.py
def until(what, probe, secs=40):
    """Wartet, bis es stimmt. Zeit, in der sich der Bildschirm gar nicht lesen liess, zählt nicht mit, aber höchstens zwei Minuten lang: Über die App sagt ein misslungener Blick nichts."""
    end, blind = time.time() + secs, BLIND
    while time.time() < end + min(120, BLIND - blind):
        r = probe()
        if r: print("ok  ", what, flush=True); return r
        # Der Startbildschirm langsamer Emulatoren und Android selbst melden sich gern als "reagiert nicht" – unsere App darf das nicht.
        if find("Launcher isn't responding", False) or find("Process system isn't responding"): tap_node(find("Wait") or find("Close app"))
        for clear in IN_THE_WAY: clear()
        time.sleep(1)
    shot("fehler"); print("\n".join(sorted({n.get("text") or n.get("content-desc") for n in screen()} - {""})))
    raise SystemExit("FEHLT: " + what)

def chosen(nodes, n):
    """Ist das gewählt? Compose meldet „selected“ nur bei Reitern unter diesem Namen, sonst als „checked“. Und liegt etwas in der Kachel, steht ihr Name in einem eigenen Knoten darin, mit denselben Grenzen oder gleich darunter.
    Wo auch ein Tipp knapp daneben zählt, ist die Kachel grösser als ihr Name, und zwar nicht rundum gleich: Sie endet, wo die nächste beginnt."""
    up = getattr(n, "up", None)
    return n.get("checked") == "true" or up is not None and up.get("checked") == "true" and not up.get("content-desc") or any(m.get("checked") == "true" and m.get("bounds") == n.get("bounds") for m in nodes)

def tap_node(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")

def tap(text, exact=True): tap_node(until(f"„{text}“ zu sehen", lambda: find(text, exact)))

def scroll_to(text, exact=True):
    """Auf kleinen Bildschirmen liegt manches der Startseite unter dem Rand."""
    before = None
    def probe():
        nonlocal before
        w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
        n = find(text, exact)
        if n is not None:
            # Listen laufen unter der Leiste durch: Was dort liegt, muss erst hervorgeholt werden. Bewegt es sich nicht mehr, ist die Seite zu Ende.
            where = n.get("bounds"); _, y1, _, y2 = map(int, re.findall(r"\d+", where))
            if (y1 + y2) / 2 < h * 0.76 or where == before: return True
            before = where
        shell(f"input swipe {w // 2} {h * 7 // 10} {w // 2} {h * 4 // 10} 600")
    # Bis zur fünften Karte braucht ein langsamer Emulator allein für das Wischen und Hinschauen schon 65 bis 100 Sekunden.
    until(f"„{text}“ auf der Startseite", probe, 180)

def greeted():
    """Steht die Begrüssung auf der Startseite? Auf einem niedrigen Handy kommt sie erst nach der Reihe mit den laufenden Sendern und damit vielleicht unter dem Rand: dann ein kleines Stück hinunter. Auf dem Fold steht sie darüber, erscheint aber manchmal erst nach der Reihe: Ist die Reihe schon weggewischt, geht es darum wieder ganz nach oben."""
    if find("Deine Startseite lernt dich kennen"): return True
    w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1]); swipe = lambda a, b: shell(f"input swipe {w // 2} {h * a // 100} {w // 2} {h * b // 100} 600")
    if find("Jetzt im Fernsehen"): swipe(65, 53)
    elif find("Zum Entdecken") or find("Neue Filme"): swipe(30, 80); swipe(30, 80); time.sleep(1); return find("Deine Startseite lernt dich kennen")

def snap(name):
    """Nur ablegen, ohne es ins Protokoll zu schreiben."""
    # Faltbare haben zwei Bildschirme. Einer ist aus, sein Bild ist schwarz und darum das kleinere.
    screens = re.findall(r"^Display (\d+)", shell("dumpsys SurfaceFlinger --display-id"), re.M)
    shots = [adb("exec-out", "screencap", "-p", *(["-d", s] if len(screens) > 1 else []), raw=True) for s in screens or [""]]
    open(f"{OUT}/{name}.png", "wb").write(max((s[max(s.find(b"\x89PNG"), 0):] for s in shots), key=len))

def shot(name):
    snap(name)
    small = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "scale='if(gt(iw*1.1,ih),640,300)':-2", "-q:v", "8", "-f", "mjpeg", "-"], capture_output=True).stdout
    print(f"BILD {name} {base64.b64encode(small).decode()}", flush=True)

def lit(name):
    """Das Foto [name], neu gemacht, zeigt wirklich ein helles Bild und nicht eine schwarze Fläche. Dass geladen wird und Ton kommt, sagt darüber nichts.
    Der Emulator verliert manchmal für ein Foto das Bild des Videos („Failed to find ColorBuffer: 0“), darum mit until fragen: Eine App ohne Bild bleibt schwarz."""
    shot(name); raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "scale=64:64", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True).stdout
    return len(raw) > 0 and sum(v > 60 for v in raw) > len(raw) * 0.25

# ---- Abschnitte, die nicht voneinander abhängen ----

FAILED = []
def step(what, work):
    """Ein Abschnitt für sich: Scheitert er, steht gleich da, was zu sehen war und was App und Gegenstelle gemeldet haben, und der nächste kommt trotzdem dran. Ob es stimmte, sagt [all_good] am Schluss."""
    print(f"\n==== {what}", flush=True); start = time.time()
    try: work(); print(f"==== in Ordnung: {what} ({time.time() - start:.0f} s)", flush=True); return True
    except (SystemExit, AssertionError, subprocess.SubprocessError, OSError, ValueError, KeyError, IndexError, TypeError, StopIteration, ET.ParseError) as e:
        why = str(e) or type(e).__name__
        FAILED.append(f"{what}: {why}"); print(f"!!!! {what}: {type(e).__name__}: {why}", flush=True)
        # Ohne Emulator scheitert alles Weitere auch, nur langsamer.
        if "antwortet nicht mehr" in why: raise SystemExit("FEHLT: " + "; ".join(FAILED))
        import traceback; print("".join(traceback.format_tb(e.__traceback__)[-4:]), end=""); explain("fehler-" + re.sub(r"\W+", "-", what.lower())[:40]); return False

def explain(name):
    """Was beim Scheitern zu wissen hilft: das Bild, alle Texte darauf, was vorn liegt und was App und Gegenstelle zuletzt gemeldet haben."""
    try:
        shot(name); print("Zu sehen:", " | ".join(dict.fromkeys(t for n in screen() for t in (n.get("text"), n.get("content-desc")) if t))[:3000])
        print("Vorn:", *[l.strip() for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l][:2])
        print("App:", adb("logcat", "-d", "-v", "time", "-s", "MeinPlayer")[-2500:]); print("Abstürze:", "\n".join(crashes()) or "keine")
    except (SystemExit, Exception) as e: print("Mehr ist nicht zu erfahren:", e)
    if os.path.exists(f"{OUT}/gegenstelle.log"): print("Gegenstelle:", *[l[:400].rstrip() for l in open(f"{OUT}/gegenstelle.log", errors="replace").readlines()[-25:]], sep="\n", flush=True)

def all_good():
    if crashes(): FAILED.append("Abstürze im Protokoll:\n" + "\n".join(crashes()))
    if FAILED: raise SystemExit(f"FEHLT: {len(FAILED)} Abschnitte sind gescheitert\n- " + "\n- ".join(FAILED))
    print("ALLES OK")

def crashes(): return [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if "app.meinplayer" in l]

def sounding():
    """Gibt die App gerade wirklich Ton aus? Android führt Buch über jeden laufenden Player."""
    return any("state:started" in l and any(f"u/pid:{u}/" in l for u in uids()) for l in playbacks())

def playbacks(): return [l for l in shell("dumpsys audio").splitlines() if "AudioPlaybackConfiguration" in l or "u/pid:" in l]

UIDS = []
def uids():
    """Nummern unserer Apps. Die Prozessnummer taugt nicht, Android 8 findet sie nicht für mehrere Namen zugleich."""
    if not UIDS: UIDS.extend(re.findall(r"package:app\.meinplayer\S* uid:(\d+)", shell("cmd package list packages -U app.meinplayer")) or re.findall(r"userId=(\d+)", shell("dumpsys package app.meinplayer")))
    return UIDS

def intro(again=True):
    """Beim ersten Öffnen spielen Logo und Klang. Beide dauern nur Sekunden, darum ohne Umwege nachsehen."""
    end = time.time() + 25; seen = []
    while not sounding():
        seen += [l for l in playbacks() if l not in seen]
        if time.time() > end and again:
            # Frisch gestartete Emulatoren sind manchmal so überlastet, dass die App nach drei Sekunden ohne Logo weitermacht. Das darf sie, aber nicht zweimal.
            print("Kein Klang beim ersten Start, noch einmal:", adb("logcat", "-d", "-v", "time", "-s", "MeinPlayer")[-1500:])
            app = re.findall(r"package:(app\.meinplayer\S*)", shell("cmd package list packages app.meinplayer"))[0]
            time.sleep(20); shell(f"am force-stop {app}"); shell(f"monkey -p {app} -c android.intent.category.{'LEANBACK_LAUNCHER' if app.endswith('.tv') else 'LAUNCHER'} 1")
            return intro(again=False)
        if time.time() > end:
            shot("fehler"); print("Apps", UIDS, *seen, adb("logcat", "-d", "-v", "time", "-s", "MeinPlayer", "MediaPlayer", "NuPlayer", "ActivityManager")[-4000:], sep="\n"); raise SystemExit("FEHLT: Klang beim Start")
        time.sleep(0.2)
    time.sleep(1.2)
    shot("00-logo"); print("ok   Logo und Klang beim Start", flush=True)

def requests(part): return [l for l in open(LOG) if part in l]

def busy(*users):
    """Über diese Zugänge schaut gerade jemand anderes."""
    urllib.request.urlopen("http://127.0.0.1:18080/belegt?" + ",".join(users)).read()

def unlock():
    """Koppeln ist Sache der Eltern: Ist eine PIN gesetzt und eine Weile her, fragt die App danach."""
    time.sleep(1)
    if any("Vier Ziffern" in (n.get("text") or "") for n in legible()):
        for d in "2580": tap(d)

def share(peer):
    """Einmal erlauben, dann gehen die Zugänge in beide Richtungen."""
    until("Frage nach dem Verteilen der Zugänge", lambda: find("Zugänge auf alle Geräte?"))
    shot("sync-3-zugaenge"); tap("Ja, verteilen")
    def arrived():
        if "[anna] TEILEN true" in peer.last("ZUGAENGE"): return True
        peer.say("jetzt"); time.sleep(4)
    until("Zugang kommt drüben an", arrived)
    peer.say("zugang bert bertgeheim http://10.0.2.2:18080")

def install():
    shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed")
    adb("logcat", "-G", "8M"); adb("logcat", "-c")
    put_on(APK)

def update_from_old(start):
    """Wie zu Hause: Die Version 3.2 ist angemeldet, dann kommt die neue darüber."""
    # Zurück zu einer kleineren Nummer lässt Android niemanden: Erst muss die neue weg.
    print("Neue wieder weg:", adb("uninstall", "app.meinplayer").strip()); assert not installed(), "Die neue Version liegt noch auf dem Gerät"
    put_on("MeinPlayer-3.2.apk"); v = installed(); print("Version", v); assert v == "3.2", f"Auf dem Gerät liegt nicht die 3.2, sondern {v}"
    start(); until("Vorspann der alten Version vorbei", lambda: find("Willkommen", False), 60)
    enter_link(); sign_in()
    until("Alte Version angemeldet", greeted, 60)
    put_on(APK); v = installed(); print("Version", v); assert VERSION in v, f"Die neue Version liegt nicht über der alten: {v}"; start()
    until("Nach dem Update noch angemeldet", greeted, 60)
    shell("pm clear app.meinplayer")

def enter_link():
    """Zugangsdaten als Playlist-Link eintippen."""
    until("Anmeldung", lambda: find("Willkommen", False))
    tap_node(next(n for n in screen() if n.get("class") == "android.widget.EditText"))
    link = "http://10.0.2.2:18080/get.php?username=anna&password=geheim"
    for _ in range(4):  # frisch gestartete Emulatoren verschlucken gelegentlich Tasten
        for i in range(0, len(link), 8):
            shell(f"input text '{link[i:i + 8]}'")
            time.sleep(0.3)
        if find(link): break
        shell("input keyevent 123; for i in $(seq 70); do echo 67; done | xargs input keyevent")
    until("Link vollständig getippt", lambda: find(link))
    shell("input keyevent 111")

def sign_in():
    """Auf einem niedrigen Bildschirm liegt der Knopf unter der Tastatur: dann hochwischen wie von Hand."""
    def probe():
        if find("Anmelden"): return True
        w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
        shell(f"input swipe {w // 2} {h * 45 // 100} {w // 2} {h * 20 // 100} 500")
    until("Knopf zum Anmelden", probe); time.sleep(1); tap("Anmelden")

class Saves:
    def __init__(self, open, aside, dropped): self.open, self.aside, self.dropped = open, aside, dropped
    def __str__(self): return f"offen {[(s[:8], *r) for s, *r in self.open]}, aufgehoben {[(s[:8], *r) for s, *r in self.aside]}, gelöscht {self.dropped}"
    @property
    def shas(self): return sorted(s for s, *_ in self.open)

class Peer:
    """Ein zweites Gerät im Netz (Peer.kt), mit dem die App ihre Profile abgleicht."""
    def __init__(self, name):
        # Anrufe beim Emulator laufen über den Rechner. Der Anschluss ist damit vergeben, das zweite Gerät nimmt von selbst einen anderen.
        print(adb("forward", "tcp:8898", "tcp:8898"))
        self.log = f"{OUT}/gegenstelle.log"; self.rounds = 0
        java = f"{os.environ['JAVA_HOME']}/bin/java" if "JAVA_HOME" in os.environ else "java"
        self.p = subprocess.Popen([java, "-jar", "Gegenstelle.jar", f"{OUT}/gegenstelle", name], stdin=subprocess.PIPE, stdout=open(self.log, "w"), stderr=subprocess.STDOUT)
    def say(self, line): self.rounds += line == "jetzt"; self.p.stdin.write((line + "\n").encode()); self.p.stdin.flush()
    def last(self, kind): return next((l.strip() for l in reversed(open(self.log).readlines()) if l.startswith(kind + " ")), "")
    def sees(self, kind, text): return lambda: text in self.last(kind)
    def count(self, start): return sum(l.startswith(start) for l in open(self.log, errors="replace"))
    def ask(self, line, answer, secs=30):
        """Schickt einen Befehl und wartet auf die Antwort darauf, ohne das Gerät anzusehen: Der Bildschirm darf dabei aus sein."""
        before, bad = self.count(answer), self.count("FEHLER "); self.say(line); end = time.time() + secs
        while self.count(answer) == before:
            if self.count("FEHLER ") > bad: raise SystemExit(f"FEHLT: Gegenstelle bei „{line}“: {self.last('FEHLER')}")
            if self.p.poll() is not None or time.time() > end: raise SystemExit(f"FEHLT: Gegenstelle antwortet nicht auf „{line}“ (erwartet: {answer}…), beendet: {self.p.poll()}")
            time.sleep(.2)
        return next(l.strip() for l in reversed(open(self.log, errors="replace").readlines()) if l.startswith(answer))
    def call(self, what, probe, secs=90):
        """Ruft die App immer wieder an, bis [probe] stimmt."""
        end = time.time() + secs
        while time.time() < end:
            r = probe()
            if r: print("ok  ", what, flush=True); return r
            self.say("jetzt"); time.sleep(4)
        raise SystemExit("FEHLT: " + what)
    def meet(self, what, secs=90):
        """Eine Runde, die jetzt erst beginnt und die App erreicht. Jedes „jetzt“ gibt genau eine Antwort: Erst müssen die früheren da sein, sonst zählte eine alte."""
        end = time.time() + secs
        while time.time() < end:
            if self.count("ERREICHT ") >= self.rounds:
                if "(" in self.ask("jetzt", "ERREICHT ", 40): print("ok  ", what, flush=True); return
            time.sleep(1)
        raise SystemExit(f"FEHLT: {what}: Die Gegenstelle erreicht die App nicht ({self.count('ERREICHT ')} von {self.rounds} Runden beantwortet, zuletzt: {self.last('ERREICHT')})")
    def spielbuch(self, what="an"):
        """„an“: Ab jetzt ist es ein Gerät mit 4.8. „leer“: Es hat alle Spielstände verloren."""
        self.ask(f"spielbuch {what}", f"SPIELBUCH {what}", 40)
    def stand(self, kid, game, text, apart=False):
        """Auf der Gegenstelle wurde weitergebaut, mit [apart] getrennt von allem hier. Gibt die Prüfsumme der Spieldatei zurück."""
        path = f"{OUT}/stand.txt"; open(path, "w", newline="").write(text)
        return self.ask(f"stand {kid} {game} {os.path.abspath(path)}{' getrennt' if apart else ''}", "STAND ").split()[1]
    def zeit(self, kid, what):
        """„15“ = so viele Minuten wurde dort heute gespielt, „zehn“ = heute noch 10 Minuten, „grenze 45“ = so viel am Tag."""
        self.say(f"zeit {kid} {what}")
    def zeige(self, kid, game):
        """Was das Spielbuch der Gegenstelle zu einem Spiel weiss: offene und aufgehobene Stände als (Prüfsumme, Gerät, Beschreibung). Das Gerät heisst zum Beispiel „Handy (Pixel 5)“."""
        line = self.ask(f"zeige {kid} {game}", f"ZEIGE {game} "); part = re.search(r"OFFEN \[(.*)\] AUFGEHOBEN \[(.*)\] GELOESCHT (\d+)$", line)
        saves = lambda text: re.findall(r"([0-9a-f]{64}) ((?:[^()]|\([^()]*\))*?) \(((?:[^()]|\([^()]*\))*)\)(?=, [0-9a-f]{64} |$)", text)
        return Saves(saves(part[1]), saves(part[2]), int(part[3]))
    def code(self):
        self.say("code")
        return until("Gegenstelle zeigt einen Code", lambda: (m := re.search(r"\d{6}", self.last("CODE"))) and m[0])
    def close(self): adb("forward", "--remove", "tcp:8898"); self.p.kill()

class Gate:
    """Ein Tor auf dem Weg von der Gegenstelle zur App. Es zählt, was hindurchgeht, und hält es auf Wunsch mittendrin an: So ist sicher, wo die Übertragung gerade steht. Nur der Weg von der Gegenstelle her geht hier durch, die App ruft selbst direkt an."""
    BIG = 100_000  # So viel ist nie nur ein Gruss, ein Profil oder ein Buch. Da reist ein grosser Spielstand.
    def __init__(self, port=8898, inner=18898):
        adb("forward", "--remove", f"tcp:{port}"); adb("forward", f"tcp:{inner}", f"tcp:{port}"); self.port, self.inner = port, inner; self.ready()
        self.server = socket.create_server(("127.0.0.1", port)); threading.Thread(target=self.accept, daemon=True).start()
    def ready(self, limit=None):
        """@param limit nach so vielen Bytes eines Anrufs bleibt alles stehen, bis [release] kommt; None = offen"""
        self.limit, self.hit, self.free, self.sent, self.at = limit, threading.Event(), threading.Event(), 0, 0.0
    def release(self): self.limit = None; self.free.set()
    def accept(self):
        while True:
            try: a, _ = self.server.accept()
            except OSError: return
            try: b = socket.create_connection(("127.0.0.1", self.inner), 5); b.settimeout(None)
            except OSError: a.close(); continue
            threading.Thread(target=self.pump, args=(a, b, True), daemon=True).start(); threading.Thread(target=self.pump, args=(b, a, False), daemon=True).start()
    def pump(self, x, y, toward):
        n = 0
        try:
            while d := x.recv(16384):
                limit, hit, free = self.limit, self.hit, self.free
                if toward and limit is not None and n + len(d) > limit:
                    y.sendall(d[:max(limit - n, 0)]); self.sent, self.at = limit, time.time(); hit.set(); free.wait(30); break
                y.sendall(d); n += len(d)
            else:
                if toward and self.limit is None and n > self.BIG: self.sent, self.at = n, time.time(); self.hit.set()
                y.shutdown(socket.SHUT_WR); return
        except OSError: pass
        for s in (x, y):
            try: s.shutdown(socket.SHUT_RDWR)
            except OSError: pass
            s.close()
    def close(self):
        """Wieder der gerade Weg."""
        self.release()
        try: self.server.shutdown(socket.SHUT_RDWR)
        except OSError: pass
        self.server.close(); adb("forward", "--remove", f"tcp:{self.inner}"); adb("forward", f"tcp:{self.port}", f"tcp:{self.port}")

def harbour(n, more=""):
    """Ein Spielstand vom Klotzhafen mit [n] Klötzen, geschrieben wie in Save.kt. Jeder steht in seiner eigenen Spalte. [more] ist ein früherer Stand für den Rückgängig-Pfeil."""
    return f"klotzhafen 1\n{more}\n" + ";".join(f"{i + 1},s,{i % 8},{i}" for i in range(n))

def seen_front(): return next((m[1] for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l and (m := re.search(r" ([\w.]+/[\w.]+)", l))), "nichts")
def record_return(what, icon):
    """Nur aufzeichnen, was mit einem offenen Spiel nach der Home-Taste und dem Tipp auf das App-Symbol geschieht. Entschieden wird darüber später, hier scheitert nichts. @param icon drückt auf das Symbol"""
    try:
        start = seen_front(); shell("input keyevent 3"); time.sleep(3); away = seen_front(); icon(); time.sleep(6); back = seen_front()
        texts = [t for n in screen() for t in (n.get("text"), n.get("content-desc")) if t]; shot("home-" + re.sub(r"\W+", "-", what.lower()))
        print(f"AUFGEZEICHNET {what}: vorher {start}, nach Home {away}, nach dem Symbol {back}; zu sehen: {' | '.join(dict.fromkeys(texts))[:400]}", flush=True)
    except (SystemExit, Exception) as e: print(f"AUFGEZEICHNET {what}: nichts, denn {type(e).__name__}: {e}", flush=True)

def details():
    """Wie oft und bis wann die App nach einzelnen Filmen gefragt hat."""
    return len(requests("action=get_vod_info")), time.time()
def no_details(before, since=None):
    """Für die Auswahl nach Stimmung darf die App den Anbieter nichts über einzelne Filme fragen. Ab anderthalb Minuten nach dem Öffnen sammelt sie von sich aus, höchstens alle vierzig Sekunden etwas: Das darf dazwischenkommen."""
    (had, at), (now, end) = before, details(); asked = now - had; late = since is None or end - since > 80; most = 1 + int((end - at) // 40) if late else 0
    print(f"Nachfragen zu einzelnen Filmen in {end - at:.0f} s: {asked}, von selbst wären es höchstens {most}", *requests("action=get_vod_info")[had:][:5])
    assert asked <= most, f"Für „Zum Lachen“ hat die App {asked}-mal beim Anbieter nachgefragt (von selbst höchstens {most}-mal in {end - at:.0f} s)"

def frames(app):
    """Gezeichnete Bilder in drei Sekunden. Ein ruhendes Fenster zeichnet fast nichts, sonst kostet es Strom."""
    shell(f"dumpsys gfxinfo {app} reset"); time.sleep(3)
    m = re.search(r"Total frames rendered: (\d+)", shell(f"dumpsys gfxinfo {app}"))
    return int(m[1]) if m else 0

def steps(n, app="app.meinplayer"):
    """Wartet, bis in einem Spiel [n] Schritte vergangen sind; auf einem echten Gerät sind das 60 in der Sekunde. Ein Bild holt höchstens sechs nach (rememberClock): Auf einem langsamen Emulator dauert darum alles ein Vielfaches.
    Eine ruhende Seite zeichnet gar nichts. Dann bremst auch kein Bild, und es zählt die Uhr, vorsichtig gerechnet."""
    count = lambda: int((re.search(r"Total frames rendered: (\d+)", shell(f"dumpsys gfxinfo {app}")) or [0, 0])[1])
    seen, at, end = count(), time.time(), time.time() + 180; moved = at
    while n > 0:
        if time.time() > end: shot("fehler"); raise SystemExit("FEHLT: Das Spiel steht still")
        time.sleep(.5); now, t = count(), time.time()
        if now != seen: moved = t
        n -= min(6 * (now - seen), 60 * (t - at)) if t - moved < 4 else 20 * (t - at); seen, at = now, t

def connect(app, peer, open_page):
    """Koppelt die App über die Einstellungen und prüft den Abgleich in beide Richtungen."""
    print(shell("ip -4 -o addr"))
    open_page()
    # Alte Emulatoren stehen hinter einem eigenen Router, von dort ist der Rechner nicht zu finden. Dann zeigt die App den Code.
    if int(shell("getprop ro.build.version.sdk")) < 29: return show_code(peer)
    tap("Code eingeben"); unlock()
    tap_node(until("Feld für den Code", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
    code = peer.code()
    shell(f"input text {code}")
    until("Code getippt", lambda: find(code))
    n = frames(app); print(f"ok   Fenster ruht ({n} Bilder in 3 Sekunden)", flush=True)
    assert n < 40, f"Das Fenster zeichnet ohne Pause: {n} Bilder in 3 Sekunden"
    shell("input keyevent 66")
    def misled():
        """Das Netz des Emulators schreibt in Antworten manchmal die Adresse eines seiner Namensdienste (10.0.2.3 bis 6) statt der des Rechners. Dort nimmt niemand ab, in echten Netzen gibt es das nicht."""
        tried = re.findall(r"Koppeln mit ([\d.]+):", adb("logcat", "-d", "-s", "MeinPlayer"))
        return tried and set(tried) <= {"10.0.2.3", "10.0.2.4", "10.0.2.5", "10.0.2.6"}
    def asked():
        # Nur einmal nachsehen: Erschiene die Meldung zwischen zwei Blicken, gälte die falsche Adresse als Fehler der App.
        broken = find("Verbindung ist abgebrochen", False)
        if broken and misled(): return "umgekehrt"
        if broken or find("Kein Gerät gefunden", False): print("Netz:", shell("ip route; ip neigh"), adb("logcat", "-d", "-s", "MeinPlayer")[-2500:]); print("Protokoll:", open(peer.log).read()[-1500:]); shot("sync-fehler"); raise SystemExit("FEHLT: Verbindung zur Gegenstelle")
        return find("Wer ist „Ich“?")
    if until("Frage, wer das ist", asked) == "umgekehrt":
        print("ok   Emulator nennt eine falsche Adresse, darum zeigt die App den Code", flush=True)
        tap("Abbrechen")
        return show_code(peer)
    shot("sync-1-wer")
    tap("Stefan")
    until("Gekoppelt", lambda: find("Verbunden"))
    shot("sync-2-verbunden")
    tap("Fertig")
    share(peer)
    until("Das andere Gerät steht in der Liste", lambda: find("Gegenstelle", False))
    shot("sync-3-geraete")
    until("Gegenstelle kennt die App", peer.sees("GERAETE", ":8898"))

class Bridge:
    """Antwortet auf Rundrufe anstelle der App und reicht Anrufe an sie weiter: Der Emulator ist im Netz des Rechners nicht zu sehen."""
    def __init__(self, port=8898, target=("127.0.0.1", 8898)):
        self.port, self.target, self.known = port, target, set()
        self.ear = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); self.ear.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); self.ear.bind(("", port))
        threading.Thread(target=self.listen, daemon=True).start()
    def listen(self):
        while True:
            try: data, who = self.ear.recvfrom(200)
            except OSError: return
            p = data.decode(errors="replace").split(" ")
            if len(p) != 3 or not p[0].endswith("?"): continue
            if who[0] not in self.known:
                self.known.add(who[0]); s = socket.create_server((who[0], self.port)); threading.Thread(target=self.accept, args=(s,), daemon=True).start()
            try: self.ear.sendto(f"{p[0][:-1]}! {p[1]} {self.port} app".encode(), who)
            except OSError: return
    def accept(self, s):
        while True:
            a, _ = s.accept(); b = socket.create_connection(self.target)
            for x, y in ((a, b), (b, a)): threading.Thread(target=self.pump, args=(x, y), daemon=True).start()
    def pump(self, x, y):
        try:
            while d := x.recv(65536): y.sendall(d)
            y.shutdown(socket.SHUT_WR)
        except OSError: x.close(); y.close()
    def quiet(self): self.ear.close()

def show_code(peer):
    """Die App zeigt den Code, das andere Gerät gibt ihn ein."""
    bridge = Bridge()
    tap("Code auf diesem Gerät zeigen"); unlock()
    def read():
        for n in screen():
            for v in (n.get("text"), n.get("content-desc")):
                if re.fullmatch(r"(Code )?(\d ?){6}", v or ""): return re.sub(r"\D", "", v)
    peer.say(f"verbinden {until('App zeigt einen Code', read)}")
    until("Verbunden", lambda: find("Verbunden") and find("ist dabei", False), 60)
    bridge.quiet()
    shot("sync-2-verbunden")
    tap("Fertig")
    share(peer)
    until("Das andere Gerät steht in der Liste", lambda: find("Gegenstelle", False))
    shot("sync-3-geraete")
    until("Gegenstelle kennt die App", peer.sees("GERAETE", ":8898"))

def reached(peer, what):
    """Die Gegenstelle ruft von sich aus an, wie es Fernseher und PC tun. Es zählt nur eine Runde, die jetzt erst beginnt: Beim Koppeln hat sie die App schon einmal erreicht."""
    peer.say("favorit movie:3"); peer.meet(what)
