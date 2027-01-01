"""Handgriffe für MeinPlayer Auto auf einer zweiten Anzeige, so gross wie die im Auto.
Ihre Knöpfe sieht uiautomator nicht: Android lässt nachgestellte Anzeigen bei den Bedienungshilfen aus. Darum wird nach festen Stellen getippt (gemessen an den Bildern aus PicturesTest),
und was dasteht, zeigen die Farben im Bild. Was wirklich läuft, sagen der Bericht der App, das Tonprotokoll von Android und der Anbieter."""
from collections import Counter
from laden import *

CAR = "app.meinplayer.auto"; WIDE, HIGH, DPI = 784, 445, 148
LIGHT, GOLD, BLUE = (230, 232, 236), (245, 184, 75), (74, 143, 231)

# Stellen auf der Anzeige. Die vier Türen der Startseite sind auch dann getroffen, wenn es nur drei sind.
SERIES, FILMS, LIVE, PHONE = (90, 400), (325, 400), (550, 400), (690, 400)
FACE, KID, POSTER, PLAY, BAR, NEXT_ONE = (80, 59), (391, 232), (88, 250), (300, 400), 296, (320, 300)
ROWS = [(500, 60), (500, 152), (500, 244), (500, 336)]
PAUSE, FORWARD, QUIT = (294, 400), (484, 400), (700, 400)  # Pause bei vier Knöpfen; mit „Nächste“ sind es fünf

class Car:
    number = None; frame = (0, 0, WIDE // 2, HIGH // 2)
    child = False  # Im Kinderprofil sind die Farben warm
    dark = True  # Hinter der nachgestellten Anzeige ist das Handy schwarz
    last = ()

# ---- Warten, ohne das Handy zu fragen, was dort steht ----

def wait(what, probe, secs=30):
    end = time.time() + secs
    while True:
        r = probe()
        if r: print("ok  ", what, flush=True); return r
        if time.time() > end: break
        time.sleep(0.5)
    picture("fehler"); print("FARBEN", *Car.last); print("BERICHT", *report()[-25:], sep="\n"); print("SERVER", *server_log()[-25:], sep="")
    raise SystemExit("FEHLT: " + what)

def quiet(what, secs, *wrong):
    """So lange darf nichts davon eintreten."""
    end = time.time() + secs
    while time.time() < end:
        for name, probe in wrong:
            if probe(): picture("fehler"); print("BERICHT", *report()[-25:], sep="\n"); print("SERVER", *server_log()[-25:], sep=""); raise SystemExit(f"FALSCH: {what}, aber {name}")
        time.sleep(1)
    print("ok  ", what, flush=True)

# ---- Was die drei Zeugen sagen ----

def report():
    """Der Bericht der Auto-App. Lesen darf ihn hier nur root; die üblichen Emulatoren erlauben das."""
    xml = shell(f"su 0 cat /data/data/{CAR}/shared_prefs/auto.xml")
    if "<map" not in xml: return []
    text = next((e.text or "" for e in ET.fromstring(xml[xml.find("<?xml"):].strip()) if e.get("name") == "events"), "")
    return [l for l in text.split("\n") if l]
def server_log(): return open(LOG, errors="replace").readlines()
class Since:
    """Alles, was ab jetzt dazukommt."""
    def __init__(self): self.at = max((int(l.split("\t")[0]) for l in report()), default=0); self.known = [l for l in report() if l.startswith(str(self.at))]; self.n = len(server_log())
    def said(self, text): return [l for l in report() if int(l.split("\t")[0]) >= self.at and l not in self.known and re.search(text, l)]
    def asked(self, text): return [l for l in server_log()[self.n:] if re.search(text, l)]
    def streams(self): return self.asked("STREAM AUF")
NUMBERS = {}
def uid(app):
    if app not in NUMBERS: NUMBERS[app] = re.search(rf"package:{re.escape(app)} uid:(\d+)", shell("cmd package list packages -U app.meinplayer"))[1]
    return NUMBERS[app]
def loud(app=CAR):
    """Gibt genau diese App gerade Ton aus? Die Haupt-App zählt hier nicht mit."""
    return any("state:started" in l and f"u/pid:{uid(app)}/" in l for l in playbacks())
def open_streams():
    """Was beim Anbieter gerade offen ist."""
    on = {}
    for l in server_log():
        m = re.match(r"STREAM (AUF|ZU) (\d+) (.*)", l)
        if m and m[1] == "AUF": on[m[2]] = m[3]
        elif m: on.pop(m[2], None)
    return list(on.values())
def single():
    """Ein Zugang, eine Verbindung."""
    twice = [l for l in server_log() if "ZWEI VERBINDUNGEN" in l]; assert not twice, "".join(twice)
    assert not crashes(), "\n".join(crashes())
def pid(app="app.meinplayer"): return shell(f"pidof {app}").strip()

# ---- Bilder ----

def grab(w=WIDE, h=HIGH):
    """Android zeigt die zweite Anzeige verkleinert in einem Fenster auf dem Handy: dort herausgeschnitten."""
    raw = adb("exec-out", "screencap", "-p", raw=True); x1, y1, x2, y2 = Car.frame
    return subprocess.run(["ffmpeg", "-v", "error", "-f", "png_pipe", "-i", "-", "-vf", f"crop={x2 - x1}:{y2 - y1}:{x1}:{y1},scale={w}:{h}:flags=neighbor,format=rgb24", "-frames:v", "1", "-f", "rawvideo", "-"], input=raw[max(raw.find(b"\x89PNG"), 0):], capture_output=True).stdout
def colour(p, at):
    """Die häufigste Farbe rund um die Stelle: Über dem oberen Teil liegt die Schrift des Fensters."""
    x, y = at; near = Counter()
    for yy in range(y - 8, y + 9, 2):
        for xx in range(x - 8, x + 9, 2): i = (yy * WIDE + xx) * 3; near[tuple(p[i:i + 3])] += 1
    # Android zeichnet das Fenster zu 80 % deckend. Dahinter ist Schwarz, siehe dock().
    return tuple(min(255, round(c / 0.8)) for c in near.most_common(1)[0][0])
def like(a, b): return len(a) == 3 and all(abs(x - y) <= 8 for x, y in zip(a, b))
def seen(*points):
    """Alle Stellen zeigen ihre Farbe. Ein ! davor heisst: jede andere. Mit .child daneben steht, was im Kinderprofil gilt."""
    if not Car.dark: time.sleep(10); return True  # Die Farben des Handys scheinen durch. Ob es stimmte, zeigt der nächste Schritt.
    p = grab()
    if len(p) != WIDE * HIGH * 3: return False
    Car.last = [(at, colour(p, at), want.now() if isinstance(want, Tone) else want) for at, want in points]
    return all(like(is_, want[1:] if want[0] == "!" else want) != (want[0] == "!") for _, is_, want in Car.last)
def moving():
    """Das Bild bewegt sich, und es ist eines da: Auch von Schwarz zu Bild ändert sich viel. Gemessen wird die untere Hälfte, dort liegt keine Schrift des Fensters."""
    a = grab(196, 111)[196 * 56 * 3:]; time.sleep(1.5); b = grab(196, 111)[196 * 56 * 3:]
    bright = lambda p: sum(v > 60 for v in p) > len(p) * 0.25
    return len(a) == len(b) > 0 and bright(a) and bright(b) and sum(abs(x - y) > 24 for x, y in zip(a, b)) > len(a) * 0.004
def picture(name):
    shot(name); x1, y1, x2, y2 = Car.frame
    small = subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f"{OUT}/{name}.png", "-vf", f"crop={x2 - x1}:{y2 - y1}:{x1}:{y1},scale={WIDE}:-2", f"{OUT}/{name}-auto.png", "-vf", f"crop={x2 - x1}:{y2 - y1}:{x1}:{y1}", "-q:v", "6", "-f", "mjpeg", "-"], capture_output=True).stdout
    print(f"BILD {name}-auto {base64.b64encode(small).decode()}", flush=True)

class Tone:
    """Eine Farbe an einer bestimmten Stelle: für Erwachsene und im Kinderprofil. Flächen und Hintergrund verlaufen von oben nach unten, darum gilt jede nur dort, wo sie gemessen ist."""
    def __init__(self, adult, child=None, other=False): self.adult, self.child, self.other = adult, child or adult, other
    def now(self): c = self.child if Car.child else self.adult; return ("!", *c) if self.other else c
def NOT(t): return Tone(t.adult, t.child, True)
# Gemessen an den Bildern aus PicturesTest. Die zweite Tür ist auch getroffen, wenn es nur drei sind: Dann sind sie breiter.
DOOR, DOOR_TWO, BEHIND, MAIN = Tone((45, 53, 64), (65, 51, 37)), Tone((43, 51, 62), (59, 46, 32)), Tone((18, 27, 37), (30, 26, 23)), Tone(LIGHT, GOLD)
# Links oben (bis 720 × 95 und 260 × 195) liegt die Schrift des Fensters, rechts davon scheint die Leiste des Handys durch: dort nichts prüfen.
# Die dunklen Knöpfe im laufenden Film liegen an denselben Stellen und sehen gleich aus. Nur dort steht dazwischen der helle Hauptknopf.
AT_START = ((45, 385), DOOR), ((350, 400), DOOR_TWO), ((255, 402), NOT(MAIN))
AT_ROWS = ((350, 400), NOT(DOOR_TWO)), (POSTER, NOT(BEHIND))
AT_FILM = ((262, 378), MAIN),
AT_EPISODES = ((500, 262), Tone((34, 41, 50), (46, 36, 26))), ((245, 385), NOT(MAIN))
# Von einer Serie steht unter „Auf dem Handy“ nur die eine geladene Folge.
AT_SAVED = ((320, 150), Tone((60, 72, 89), (86, 67, 42))), ((500, 250), Tone((17, 25, 33), (27, 24, 22)))
# Der oberste Sender beginnt weiter oben als alles auf der Startseite, und zwischen Gruppen und Sendern ist Hintergrund.
AT_LIVE = ((745, 104), Tone((35, 41, 50), (46, 36, 26))), ((245, 385), Tone((17, 23, 30), (24, 22, 22)))
AT_WHO = ((325, 232), Tone((105, 73, 32))),
AT_END = ((300, 252), Tone(BLUE, GOLD)),

# ---- Tippen ----

def touch(*points):
    """Mehrere Stellen folgen sich so rasch, wie Android tippt."""
    shell("; ".join(f"input -d {Car.number} tap {x} {y}" for x, y in points))
def controls(*points):
    """Nach sechs Sekunden ohne Tipp sind die Knöpfe weg, und der erste Tipp holt sie nur zurück. Stehen sie schon da, werden sie neu geholt, sonst gehen sie mitten im Tippen aus."""
    there = lambda: seen(((255, 402), MAIN))
    if there(): touch((392, 200)); time.sleep(1)
    wait("Knöpfe da", lambda: there() or touch((392, 200))); touch(*points)

def dock():
    """Das Auto ist verbunden: Es gibt eine zweite Anzeige."""
    print(shell("cmd wallpaper set-dim-amount 1.0").strip()); home()  # Schwarzer Startbildschirm: Das Fenster ist leicht durchsichtig
    shell(f"settings put global overlay_display_devices {WIDE}x{HIGH}/{DPI}")
    m = wait("Zweite Anzeige", lambda: re.search(r'DisplayInfo\{"Overlay #1[^"]*", displayId (\d+)', shell("dumpsys display")))
    Car.number = int(m[1]); time.sleep(2)
    f = re.search(r"Window\{\w+ \w+ Overlay #1.*?Frames:.*? frame=\[(-?\d+),(-?\d+)\]\[(\d+),(\d+)\]", shell("dumpsys window windows"), re.S)
    if f: Car.frame = tuple(map(int, f.groups()))
    print("Anzeige", Car.number, "zu sehen bei", Car.frame)
def home():
    """Der Startbildschirm. Nach einer Taste rahmt er etwas ein, und der Rahmen scheint durch: Der Tipp ins Leere nimmt ihn weg."""
    shell("am start --display 0 -a android.intent.action.MAIN -c android.intent.category.HOME"); time.sleep(2); shell("input -d 0 tap 540 1050")
def undock(): shell("settings delete global overlay_display_devices")

def page():
    """Tippt im Auto auf das Zeichen der App."""
    print(shell(f"am start --display {Car.number} -n {CAR}/.CarActivity").strip())
def fresh():
    """Öffnet die Seite ganz neu, wie nach dem Einsteigen."""
    shell(f"am force-stop {CAR}"); time.sleep(1); now = Since(); page()
    wait("Seite liegt auf der Anzeige im Auto", lambda: now.said(r"Geöffnet auf einer zweiten Anzeige \(Auto\)"))
    wait("Startseite im Auto", lambda: seen(*AT_START), 45); assert not loud(), "Die Seite spielt von selbst"

def visit(what, *way):
    """Geht von der frisch geöffneten Startseite los: je eine Stelle zum Tippen und woran man die nächste Seite erkennt."""
    fresh()
    for at, there in way: touch(at); wait(what, lambda: seen(*there))
    time.sleep(0.5)

def runs(now, what, phone=False, move=True):
    """Bild und Ton sind wirklich da, nicht nur bestellt."""
    wait(f"{what}: gestartet", lambda: now.said("(Sender|Folge|Film) gestartet.*" + ("vom Handy" if phone else "gestreamt")), 40)
    wait(f"{what}: erstes Bild", lambda: now.said("Erstes Bild an die Anzeige"), 40)
    wait(f"{what}: Ton", lambda: now.said("Ton läuft") and loud())
    if move: time.sleep(7); wait(f"{what}: das Bild bewegt sich", moving)
    assert len(open_streams()) == (0 if phone else 1), f"Offen beim Anbieter: {open_streams()}"
def over(what, secs=8):
    """Kein Ton mehr und nichts mehr offen."""
    wait(f"{what}: still", lambda: not loud(), secs); wait(f"{what}: Verbindung zu", lambda: not open_streams(), secs)
