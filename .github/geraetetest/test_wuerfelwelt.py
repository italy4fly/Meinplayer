"""Die Würfelwelt mit dem Finger auf Handy und Fold: Treppe, Funkelstein, frei bauen, Werkstatt, Baupläne, drehen, Nacht, klappen, abschiessen und weiterbauen. Aufruf wie test.py"""
import math
from laden import *

FOLD = os.path.basename(APK).startswith("fold")
NAMES = dict(e="Weiche Erde", s="Feiner Sand", t="Harter Stein", h="Ein Stück Baumstamm", l="Grünes Laub", w="Klares Wasser", R="Ein roter Würfel", Y="Ein gelber Würfel", B="Ein blauer Würfel", W="Ein weisser Würfel", G="Ein grüner Würfel")

# --- Der Spielstand: Was wirklich gebaut ist, steht in der Datei, siehe Save.kt. ---

class Stand:
    def __init__(self, text):
        lines = [l.split(":", 1) for l in text.split("\n") if ":" in l]; one = lambda k: next(v for n, v in lines if n == k)
        page = one("seite").split(","); self.page = page[0]; self.busy = page[2:] == ["plan"]
        rot, _, x, y = one("blick").split(","); self.rot, self.x, self.y = int(rot), float(x), float(y)
        self.hand, self.night, self.lead = one("hand"), one("nacht") == "true", one("anfang")
        self.stock = {e[0]: int(e[1:]) for e in one("vorrat").split(",")}; self.done = [d for d in one("fertig").split(",") if d]
        isle = next(v.split("|") for n, v in lines if n == "insel" and v.split("|")[0] == page[1])
        q = isle[2].split(","); self.site = (q[0], *map(int, q[1:5])) if len(q) > 1 else None
        self.world = {}
        for v in (v.split("|", 2) for n, v in lines if n == "lage"):
            if v[0] != page[1]: continue
            keys = "".join(k * int(c) for k, c in re.findall(r"(\D)(\d+)", v[2]))
            for i, k in enumerate(keys): self.world[i % 16, i // 16, int(v[1])] = k
        assert len(self.world) == 4096
    def top(self, x, y): return next((z + 1 for z in range(15, -1, -1) if self.world[x, y, z] != "."), 0)

def now():
    """Der Emulator lässt uns an die Dateien der App; geschrieben wird nach jeder Handlung."""
    for attempt in range(20):
        if attempt == 10: print("Ohne su versucht es adb selbst:", adb("root").strip()); adb("wait-for-device")
        text = shell("su 0 sh -c 'cat /data/data/app.meinplayer/files/spielen/wuerfelwelt-*.txt'" if attempt < 10 else "cat /data/data/app.meinplayer/files/spielen/wuerfelwelt-*.txt")
        try: return Stand(text)
        except (AssertionError, IndexError, KeyError, StopIteration, ValueError): time.sleep(.5)
    raise SystemExit("FEHLT: Der Spielstand ist nicht zu lesen: " + text[:300])

# --- Wo auf dem Bildschirm steht welcher Würfel? Dieselbe Rechnung wie in Sight.kt. ---

def whole(v): return math.floor(v + .5)
def box(n): return list(map(int, re.findall(r"\d+", n["bounds"])))

class Picture:
    """Ausgemessen wird beim Bauen, ohne Plan: Welcher Teil der Insel frei liegt, sagen die Knöpfe selbst."""
    def __init__(self):
        def seen(): self.nodes = screen(); d = {n["content-desc"]: n for n in self.nodes if n.get("content-desc")}; return d if {"Insel", "Pause", "Drehen", "Schaufel"} <= d.keys() else None
        at = until("Die Insel ist da", seen); self.d = d = int(re.findall(r"\d+", shell("wm density"))[-1]) / 160
        x1, y1, x2, y2 = box(at["Insel"]); self.x0, self.y0 = x1, y1; pw, ph = x2 - x1, y2 - y1; self.w, self.h = w, h = pw / d, ph / d
        pause, shovel = ([(v - o) / d for v, o in zip(box(at[k]), (x1, y1, x1, y1))] for k in ("Pause", "Schaufel"))
        radio = at.get("Radio an") or at.get("Radio aus"); tall = h > w; gap = 4 if w < 700 else 6 if not tall and h < 480 else 8
        m, b = pause[1], pause[3] - pause[1]; shelf = shovel[1] + (5 if chosen(self.nodes, at["Schaufel"]) else 0)
        if tall: self.free = (m, m + b + gap, w - m, shelf - gap)
        else: left = max(m + b, (box(radio)[2] - x1) / d if radio else 0) + gap; self.free = (left, m, w - m - b - gap, shelf - gap)
        # Auf grossen Bildschirmen malt das Spiel etwas kleiner und vergrössert dann, siehe Budget.
        for i in range(7):
            self.scale = 1 - .1 * i; sw, sh = pw * self.scale, ph * self.scale; tiles = whole((math.ceil(sw / 256) + 1) * (math.ceil(sh / 256) + 1) * 1.33); u = whole((56 if h < 480 else 64) * d * self.scale)
            if (tiles + tiles // 4) * 256 * 256 * 4 + u * u * 10 * 34 * 5 // 4 + 2 * int(sw * sh) + u * u * 4 * 30 + 9 * 1024 * 1024 <= 48 * 1024 * 1024 or i == 6: break
        self.u = u; self.ax, self.ay, self.bx, self.by, self.up = (whole(f * u) for f in (.9, .25, .45, .5, .8))
        print(f"Bild {w:.0f} x {h:.0f} dp, frei {[round(v) for v in self.free]}, Würfel {u / self.scale:.0f} Punkte, Radio {'da' if radio else 'weg'}")
    def mid(self, rot, x, y, z):
        x, y = ((x, y), (15 - y, x), (15 - x, 15 - y), (y, 15 - x))[rot]
        return (x + .5) * self.ax - (y + .5) * self.bx, (x + .5) * self.ay + (y + .5) * self.by - z * self.up
    def point(self, s, x, y, z):
        """Der Bildpunkt zu einer Stelle der Insel; z = 3 ist die Oberfläche der Wiese."""
        k = self.d * self.scale; l, t, r, b = self.free; vx, vy = self.mid(s.rot, s.x, s.y, 3); px, py = self.mid(s.rot, x, y, z)
        return self.x0 + (whole((l + r) / 2 * k - vx) + px) / self.scale, self.y0 + (whole((t + b) / 2 * k - vy) + py) / self.scale
    def inside(self, p):
        """Weit genug weg von jedem Knopf, und auch vom Rand: Dort rückte das Bild nach."""
        x, y = (p[0] - self.x0) / self.d, (p[1] - self.y0) / self.d; l, t, r, b = self.free
        return max(l + 20, self.w / 6) < x < min(r - 20, self.w * 5 / 6) and max(t + 20, self.h / 6) < y < min(b - 20, self.h * 5 / 6)
    def meets(self, s, x, y, z):
        """Welchen Würfel sieht, wer genau auf diese Stelle schaut? Der Blick kommt von vorn oben wie in Cubes.pick; was näher steht, verdeckt die Stelle, und der Finger träfe dann das."""
        det = self.ax * self.by + self.ay * self.bx; kx, ky = self.up * self.bx / det, self.up * self.ax / det
        vx, vy = ((x + .5, y + .5), (15.5 - y, x + .5), (15.5 - x, 15.5 - y), (y + .5, 15.5 - x))[s.rot]
        for i in range(int((16 - z) * 25) - 1, -1, -1):
            t = i / 25; a, b = math.floor(vx + t * kx), math.floor(vy + t * ky); c = ((a, b), (b, 15 - a), (15 - a, 15 - b), (15 - b, a))[s.rot] + (math.floor(z + t - .001),)
            if s.world.get(c, ".") != ".": return c
    def meadow(self, s):
        """Der Platz auf der Wiese, der am nächsten bei der Mitte liegt und vor dem nichts steht."""
        l, t, r, b = self.free; mid = self.x0 + (l + r) / 2 * self.d, self.y0 + (t + b) / 2 * self.d; spots = []
        for x in range(16):
            for y in range(16):
                p = self.point(s, x, y, 3)
                if s.top(x, y) == 3 and s.world[x, y, 2] == "e" and self.inside(p) and all(self.meets(s, x + i, y + j, 3) == (x, y, 2) for i in (-.35, 0, .35) for j in (-.35, 0, .35)): spots.append((math.dist(p, mid), x, y))
        if spots: return min(spots)[1:]
        # Das Kind hat das Bild weit weggeschoben: Die Wiese zurück in die Mitte ziehen. Das erste Stück Weg braucht das Spiel, um zu merken, dass gezogen wird.
        p = self.point(s, 8, 9, 3); far = [(mid[i] - p[i]) / self.d for i in (0, 1)]; long = math.hypot(*far) or 1; room = min(1 + 120 / long, .85 * (r - l) / max(abs(far[0]), 1), .85 * (b - t) / max(abs(far[1]), 1)); pull(*(v * room for v in far)); look()

def hold(key):
    """Nimmt etwas aus dem Regal, ohne Zeichen die Schaufel. Dabei merkt sich das Spiel auch, wohin es gerade schaut."""
    tap(NAMES[key] if key != "-" else "Schaufel"); until(f"{NAMES.get(key, 'Schaufel')} in der Hand", lambda: now().hand == key)
def look():
    """Nach einer Fahrt des Bildes steht der Blick erst mit der nächsten Handlung in der Datei: einmal etwas anderes nehmen und zurück."""
    steps(120); hand = now().hand
    if hand == "-":
        on = {n.get("content-desc") for n in screen()}; other = next(k for k in now().stock if NAMES.get(k) in on)
    hold("-" if hand != "-" else other); hold(hand)
def touch(what, cell, key, top=False):
    """Tippt auf einen Würfel, mit [top] auf den Boden darunter, bis dort steht, was dort stehen soll."""
    before = now().world
    for again in range(3):
        if again: print("Noch einmal:", what, cell, flush=True); shot("nochmal"); look()
        s = now(); p = PIC.point(s, *cell[:2], cell[2] if top else cell[2] + .5); shell(f"input tap {p[0]:.0f} {p[1]:.0f}"); end = time.time() + 10
        while time.time() < end:
            if now().world[cell] == key: print("ok  ", what, cell, flush=True); return
            time.sleep(.3)
    shot("fehler"); after = now().world; print("Erwartet", cell, key, "geändert", {c: before[c] + after[c] for c in before if before[c] != after[c]}); raise SystemExit("FEHLT: " + what)
def build():
    """Was in der Hand liegt, kommt irgendwo auf die freie Wiese."""
    x, y = next(p for p in (PIC.meadow(now()) for _ in range(5)) if p); key = now().hand; touch(NAMES[key] + " steht", (x, y, 3), key, top=True); return x, y

# --- Seiten ---

def front(): return any("WuerfelweltActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def pid(): return shell("pidof app.meinplayer").strip()
def start(what):
    scroll_to("Würfelwelt"); tap("Würfelwelt"); until(what, lambda: front() and find("Los")); time.sleep(4)
# Was gerade erst aufgegangen ist, nimmt in den ersten 15 Schritten noch keinen Tipp an, siehe Play.settled.
def menu(name): tap("Pause"); steps(20); tap(name)
def grey(name):
    p = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "scale=64:64,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout; return sum(p) / max(len(p), 1)

# --- Messen. Der Emulator hat keinen Grafikchip: Die Bilder je Sekunde sagen nichts über ein echtes Gerät. ---

def memory():
    kb = {k: int(v) for k, v in re.findall(r"^\s*(Java Heap|Native Heap|Graphics|TOTAL PSS|TOTAL):\s+(\d+)", shell("dumpsys meminfo app.meinplayer"), re.M)}
    return " ".join(f"{k} {v // 1024} MB," for k, v in kb.items()).rstrip(","), kb.get("TOTAL PSS", kb.get("TOTAL", 0)) // 1024
def pull(dx, dy):
    """Weit gezogen rückt das Bild mit, gebaut wird dabei nichts."""
    l, t, r, b = PIC.free; x, y = PIC.x0 + (l + r) / 2 * PIC.d, PIC.y0 + (t + b) / 2 * PIC.d; dx, dy = (v * PIC.d for v in (dx, dy))
    shell(f"input swipe {x - dx / 2:.0f} {y - dy / 2:.0f} {x + dx / 2:.0f} {y + dy / 2:.0f} 900")
def count(what, act):
    """Fünfmal schieben, viermal tippen, und was Android dabei an Bildern gezählt hat."""
    shell("dumpsys gfxinfo app.meinplayer reset"); began = time.time()
    for q in ((-200, 0), (200, 0), (0, -150), (0, 150), (-160, -110)): pull(*q)
    pulled = time.time() - began
    for i in range(1, 5): act(i)
    info = shell("dumpsys gfxinfo app.meinplayer"); took = time.time() - began; found = {k: re.search(re.escape(k) + r": *(.*)", info) for k in ("Total frames rendered", "Janky frames", "50th percentile", "90th percentile", "95th percentile", "99th percentile")}
    print(f"MESSUNG {what}: {took:.0f} s, davon {pulled:.0f} s geschoben;", *(f"{k} {m[1].strip()};" for k, m in found.items() if m), flush=True); return found["Total frames rendered"]
def measure(what):
    s = now()
    def turn(i): tap("Drehen"); until(f"{i}-mal gedreht", lambda: now().rot == (s.rot + i) % 4)
    m = count(what, turn); words, total = memory(); print(f"SPEICHER {what}: {words}", flush=True)
    assert m and int(m[1]) > 20, "Beim Schieben und Drehen wird kaum gezeichnet"; assert 0 < total < 900, f"{total} MB sind zu viel"
    n = now(); assert n.world == s.world, "Schieben oder Drehen hat etwas gebaut"; assert abs(n.x - s.x) + abs(n.y - s.y) > .5, "Das Bild ist nicht mitgekommen"

print(adb("install", "-r", APK)); prepare()
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()

# Der Anfang: eine Treppe für den Wolli, dann der Funkelstein
start("Die Würfelwelt ist offen"); print("SPEICHER am Anfang:", memory()[0]); shot("ww-1-hallo"); tap("Los"); PIC = Picture(); steps(60); shot("ww-2-anfang")
for c in ((7, 5, 3), (8, 5, 3), (7, 5, 4)): touch("Stufe", c, "R")
until("Der Wolli ist unten", lambda: now().lead == "SPARK"); steps(300); shot("ww-3-mumpel")
hold("-"); touch("Der Funkelstein ist ausgegraben", (4, 5, 3), "."); assert "f" in now().stock, "Der Funkelstein liegt nicht im Regal"
until("Jetzt ist freies Bauen", lambda: now().lead == "FREE")

# Frei bauen: drei nebeneinander, einer obendrauf, einer weggegraben, und ein Schritt zurück
hold("B"); blue = [build() for _ in range(3)]; hold("Y"); x, y = blue[-1]; touch("Der gelbe sitzt obendrauf", (x, y, 4), "Y", top=True); shot("ww-4-frei")
hold("-"); touch("Wieder weggegraben", (x, y, 4), "."); tap("Rückgängig"); until("Rückgängig holt ihn zurück", lambda: now().world[x, y, 4] == "Y")

# Werkstatt: Aus einem Stamm werden Bretter, aus zwei Tropfen wird Grün
tap("Werkstatt"); until("Die Werkstatt ist offen", lambda: find("Säge")); steps(20)
def sawn():
    if "b" in now().stock: return True
    tap(NAMES["h"]); tap("Säge")
until("Bretter gesägt", sawn); shot("ww-5-werkstatt")
def mixed():
    # Solange die Säge läuft, nimmt der Topf noch keinen Tropfen an.
    if "G" in now().stock: return True
    for drop in ("Gelber Tropfen", "Blauer Tropfen"): tap(drop)
until("Grün gemischt", mixed); time.sleep(3); tap("Zurück zur Insel"); until("Zurück auf der Insel", lambda: now().page == "WORLD" and find("Drehen")); assert now().hand == "G", "Das Grün liegt nicht in der Hand"
look(); build()

# Baupläne: den Turm ganz, die Treppe nur angefangen
def plan(title, name):
    tap("Baupläne"); steps(20); tap("Bauplan " + title); until(f"Der Plan „{title}“ ist offen", lambda: (s := now()).busy and s.site and s.site[0] == name); time.sleep(4); look()
def place(cell, key):
    _, x, y, z, rot = now().site; x, y, z = x + cell[0], y + cell[1], z + cell[2]
    touch("Im Plan", (((x, y), (y, 15 - x), (15 - x, 15 - y), (15 - y, x))[rot] + (z,)), key)
tap("Baupläne"); until("Die Pläne liegen da", lambda: find("Bauplan Kleiner Turm")); time.sleep(2); shot("ww-6-plaene"); tap("Zurück zur Insel")
plan("Kleiner Turm", "turm"); shot("ww-7-plan")
for z in range(4): place((0, 0, z), "tttR"[z])
until("Der Turm steht", lambda: (s := now()).done == ["turm"] and not s.busy and not s.site); time.sleep(1); shot("ww-8-turm")
plan("Treppe", "treppe"); place((0, 0, 0), "t"); place((1, 0, 0), "t"); until("Das Rechenblatt kommt", lambda: find("Bündel mit 1")); steps(20); shot("ww-9-rechnen")
tap("Bündel mit 1"); until("Richtig gerechnet", lambda: not find("Bündel mit 1") and find("Plan verlassen")); place((2, 0, 0), "t"); shot("ww-10-treppe")
tap("Plan verlassen"); until("Der Plan wartet", lambda: not (s := now()).busy and s.site)

# Schauen und messen, am Tag und in der Nacht
tap("Ganze Insel"); until("Die ganze Insel ist zu sehen", lambda: find("Näher")); time.sleep(1); shot("ww-11-ganz"); tap("Näher"); until("Wieder nah", lambda: find("Ganze Insel"))
look(); measure("am Tag"); shot("ww-12-tag")
menu("Nacht"); until("Es ist Nacht", lambda: now().night); time.sleep(12); shot("ww-13-nacht"); print("Helligkeit:", *[f"{grey(n):.0f}" for n in ("ww-12-tag", "ww-13-nacht")]); assert grey("ww-13-nacht") < grey("ww-12-tag") * .9, "Die Nacht ist nicht dunkler"
measure("in der Nacht"); menu("Tag"); until("Es ist wieder Tag", lambda: not now().night)
menu("Meine Inseln"); until("Die Inseln liegen da", lambda: find("Insel 1") and find("Neue Insel")); time.sleep(2); shot("ww-14-inseln"); tap("Zurück zur Insel"); until("Wieder auf der Insel", lambda: find("Drehen"))

# Klappen am Fold, wenden am Handy: Das Spiel bleibt offen, und der Finger trifft auch danach.
me, world = pid(), now().world
def ready(name):
    global PIC
    if not front(): print("Das Spiel liegt nicht mehr vorn"); open_app(); tab("Spielen"); start("Wieder geöffnet"); tap("Los")
    PIC = Picture(); shot(name); assert now().world == world, "Die Insel hat sich verändert"
if FOLD:
    def swing(a, b):
        for i in range(25): adb("emu", "sensor", "set", "hinge-angle0", str(a + (b - a) * i / 24)); time.sleep(.05)
        # Zugeklappt sperrt Android den Bildschirm manchmal von selbst: wecken und hochwischen.
        time.sleep(4); shell("input keyevent 224"); shell("wm dismiss-keyguard"); time.sleep(3)
    swing(180, 0); ready("ww-15-zu"); look(); build(); world = now().world
    swing(0, 180); ready("ww-16-offen")
else:
    for i in range(4): adb("emu", "rotate"); time.sleep(3); print("Lage", shell("dumpsys window displays | grep -m1 -o 'mRotation=[A-Z0-9_]*'").strip()); shot("ww-15-gewendet") if i == 2 else None
    ready("ww-16-zurueck")
assert pid() == me, "Beim Klappen oder Wenden hat die App neu begonnen"
look(); build()

# Abgeschossen: Danach steht alles noch da, und auch der letzte Schritt lässt sich noch zurücknehmen.
s = now(); time.sleep(1); shot("ww-17-vorher"); shell("am force-stop app.meinplayer"); open_app(); tab("Spielen"); start("Nach dem Abschiessen wieder offen"); n = now()
assert (n.world, n.stock, n.done, n.site, n.hand) == (s.world, s.stock, s.done, s.site, s.hand), "Nach dem Abschiessen fehlt etwas"
tap("Los"); until("Die Insel ist wieder da", lambda: find("Drehen")); time.sleep(3); shot("ww-18-nachher"); assert now().world == s.world, "Die Insel hat sich verändert"
tap("Rückgängig"); until("Ein Schritt zurück geht noch", lambda: sum(a != b for a, b in zip(now().world.values(), s.world.values())) == 1)

# Hinaus geht es über die Nacht
print("SPEICHER am Ende:", memory()[0]); menu("Fertig"); until("Gute Nacht", lambda: find("Weiterspielen") and find("Tschüss")); time.sleep(3); shot("ww-19-gutenacht")
until("Zurück bei den Spielen", lambda: not front() or (n := find("Tschüss")) and tap_node(n)); until("Die Karte ist da", lambda: find("Würfelwelt"))
# Zum Vergleich dieselben Griffe in einem zweiten Spiel: Erst daneben sagt eine Zahl vom Emulator etwas.
scroll_to("Inselretter"); tap("Inselretter"); until("Inselretter ist offen", lambda: any("InselretterActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l) and find("Los")); time.sleep(4); tap("Los")
until("Die Helfer stehen bereit", lambda: find("Tamo")); time.sleep(3); count("Vergleich Inselretter", lambda i: tap(("Tamo", "Runa", "Jorin", "Nelja")[i - 1])); shot("ww-20-inselretter")
assert not crashes(), "\n".join(crashes()); assert "ANR in app.meinplayer" not in adb("logcat", "-d", "-s", "ActivityManager"), "Das Spiel hing"
print("ALLES OK")
