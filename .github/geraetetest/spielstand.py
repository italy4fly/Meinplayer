"""Handgriffe rund um Spielstände am Handy und Fold: was wirklich in den Dateien der App steht, zwischen Mia und den Eltern wechseln, ein Spiel öffnen und wieder verlassen."""
import hashlib, json
from laden import *

PKG = "app.meinplayer"
HOME = f"/data/data/{PKG}/files"
GAMES = dict(klotzhafen=("Klotzhafen", "KlotzhafenActivity"), heldenkino=("Heldenkino", "HeldenkinoActivity"), inselretter=("Inselretter", "InselretterActivity"), wuerfelwelt=("Würfelwelt", "WuerfelweltActivity"), sternenreise=("Sternenreise", "SternenreiseActivity"))
TWICE, KEPT, WHICH = "Zwei Spielstände von Mia", "Aufgehobene Spielstände", "Welcher Stand soll weitergehen?"
SECOND = "Von diesem Spiel gibt es noch einen zweiten Stand"

# Je Spiel ein gültiger Stand, wie ihn die 4.7 schreibt, für die Spiele, in denen hier niemand wirklich spielt.
STAR = b'sternenreise 1\n{"v":1,"name":"Sternenkind","settings":{"voice":true,"sound":true,"auto":true,"capsOnly":false,"adapt":true,"explain":false,"slow":false,"calm":false,"len":5,"plan":4,"planStop":false,"theme":"mix"},"games":{"plus":{"level":2,"good":1,"rounds":9,"hist":[80,100]}},"stickers":[],"stars":3}'
PLAYED = dict(heldenkino=b"heldenkino 1\nseite:FOYER,0,0,0,BODY,PLACE\nheld:1", inselretter=b"inselretter 1\nseite:HOME,0,0\ngeholfen:0,1\nfarben:3,1,0,5", sternenreise=STAR)

# ---- Die Dateien der App. Der Emulator lässt uns daran, ein echtes Gerät nicht. ----

ROOT = []
def root(cmd):
    """Ein Befehl mit allen Rechten, seine Ausgabe Byte für Byte. Ohne su versucht es adb selbst."""
    if not ROOT:
        ROOT.append("su 0 " if "uid=0" in shell("su 0 id") else "")
        if not ROOT[0]: print("Ohne su:", adb("root").strip()); time.sleep(3); adb("wait-for-device")
        if "uid=0" not in shell(ROOT[0] + "id"): raise SystemExit("FEHLT: Zugriff auf die Dateien der App")
    return adb("exec-out", f"{ROOT[0]}sh -c '{cmd} 2>/dev/null'", raw=True)
def inside(path): return root(f"cat {HOME}/{path}")
def sums(pattern):
    """Prüfsumme je Datei, alles auf einmal."""
    return {n.rsplit("/", 1)[-1]: s for s, n in (l.split(None, 1) for l in root(f"sha256sum {HOME}/{pattern}").decode(errors="replace").splitlines() if re.match(r"[0-9a-f]{64} ", l))}
def put(path, data):
    """Mit cat, damit eine Datei, die es schon gibt, der App gehören bleibt; eine neue wird ihr geschenkt."""
    local = f"{OUT}/hinein"; open(local, "wb").write(data); adb("push", local, "/data/local/tmp/hinein"); owner = root(f"stat -c %U:%G {HOME}").decode().strip()
    root(f"mkdir -p {HOME}/{os.path.dirname(path)}; cat /data/local/tmp/hinein > {HOME}/{path}; chown {owner} {HOME}/{path}; chmod 600 {HOME}/{path}; restorecon {HOME}/{path}")
    assert inside(path) == data, f"{path} liess sich nicht schreiben"

def mia():
    """Die Kennung von Mias Profil. Beim Koppeln kann sie sich ändern, darum jedes Mal frisch."""
    text = inside("family.json")
    try: return next(p["id"] for p in json.loads(text)["profiles"] if p["name"] == "Mia")
    except (ValueError, StopIteration): raise SystemExit(f"FEHLT: Mias Profil in family.json ({len(text)} Bytes)")
def path(game): return f"spielen/{game}-{mia()}.txt"
def save(game): return inside(path(game))
def sha(game): return hashlib.sha256(save(game)).hexdigest()
def book():
    """Das Spielbuch des Handys für Mia: je Spiel ihre Stände."""
    return json.loads(inside("spielbuch.json")).get("book", {}).get("kids", {}).get(mia(), {}).get("saves", {})
def heads(game, saves=None): return [(h["id"], h["sha"]) for h in (book() if saves is None else saves).get(game, {}).get("heads", [])]
def town(text): return text.decode(errors="replace").split("\n")[-1]

# ---- Wer schaut? ----

def front(name): return any(name in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def icon():
    """Wie ein Tipp auf das App-Symbol: dieselbe Absicht samt denselben Zusätzen wie vom Startbildschirm."""
    shell(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n {PKG}/.MainActivity")
def fresh():
    """Neu gestartet: Die Seite steht oben, und die Eltern-PIN gilt nicht mehr von vorhin."""
    shell(f"am force-stop {PKG}"); open_app(); until("Die App ist da", lambda: front("MainActivity") and find("Profil wechseln"), 60)
def faces(): tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1)
def as_parent():
    fresh()
    if find("Spielen"):
        # Nach dem Koppeln heisst das Profil wie auf dem anderen Gerät.
        faces(); tap_node(until("Gesicht der Eltern", lambda: find("Stefan") or find("Ich"))); until("PIN-Abfrage", lambda: find("Vier Ziffern", False)); pin("2580")
        until("Bei den Eltern", lambda: find("Start") and not find("Spielen")); fresh()
def as_mia():
    fresh()
    if not find("Spielen"): faces(); tap("Mia")
    tab("Spielen"); until("Mias Seite mit den Spielen", lambda: find("Klotzhafen", False))
def settings(entry, exact=True):
    """In die Einstellungen und hinunter bis zu diesem Eintrag."""
    tab("Start"); faces(); tap("Einstellungen"); scroll_to(entry, exact)

# ---- Ein Spiel öffnen und verlassen ----

def to_top(w, h):
    """Die Seite mit den Spielen nach oben holen. Nicht mit „input swipe“: Braucht das Gerät zum Hinlegen des Fingers länger als der ganze Wisch dauert, etwa gleich nach einem Spiel im Querformat,
    fällt jede Bewegung aus, und aus dem Wisch wird ein Tipp auf die Karte darunter. Einzeln geschickt, kommt die Bewegung immer an."""
    for _ in range(3): shell("; ".join(f"input motionevent {what} {w // 2} {h * y // 100}" for what, y in (("DOWN", 25), ("MOVE", 40), ("MOVE", 60), ("MOVE", 80), ("UP", 80))))
def open_game(game):
    title, activity = GAMES[game]; w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
    to_top(w, h); scroll_to(title, False); tap(title, False); until(f"{title} ist offen", lambda: front(activity), 60)
    # Die Sternenreise ist eine Webseite, sie sagt nicht immer, was darauf steht.
    if game == "sternenreise": time.sleep(10)
    else: until(f"{title} sagt hallo", lambda: find("Los"), 60); time.sleep(2)
def leave():
    """Hinaus, wie es das Spiel anbietet: zurück, und im Menü „Fertig für heute“ und im Gute-Nacht-Bild „Tschüss“."""
    night, blind = [], []
    def probe():
        if front("MainActivity"): return True
        # Alles aus einer Lesung: Dreimal nachsehen dauert auf einem langsamen Gerät über eine halbe Minute. Und lässt sich der Bildschirm gerade nicht lesen, wird nichts gedrückt: Ein blindes Zurück schlösse das Menü wieder.
        nodes = screen(); n = next((n for t in ("Tschüss", "Fertig für heute", "Fertig") for n in reversed(nodes) if t in (n.get("text"), n.get("content-desc"))), None)
        if not nodes:
            # Das Gute-Nacht-Bild der Würfelwelt zeichnet der Emulator auf dem Fold so langsam, dass es sich minutenlang nicht lesen lässt. Dort schliesst Zurück das Spiel, also ist es nach drei solchen Blicken erlaubt.
            blind.append(1)
            if night and len(blind) % 3 == 0: shell("input keyevent 4")
            return
        blind.clear()
        if n is not None:
            if "Fertig" in (n.get("text") or n.get("content-desc")): night.append(1)
            tap_node(n)
        else: shell("input keyevent 4")
        time.sleep(3)
    until("Zurück in der App", probe, 300)

def couple():
    """Bei den Eltern mit einer Gegenstelle koppeln. Sie ist danach noch ein altes Gerät ohne Spielbuch, siehe [Peer.spielbuch]."""
    as_parent(); peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")
    def devices(): settings("Geräte abgleichen"); tap("Geräte abgleichen")
    connect(PKG, peer, devices); return peer

def same_on_both(saves): return saves if all(sorted(s for _, s in here) == there.shas for here, there in saves.values()) else None
def untouched(peer, games=GAMES):
    """Jedes Spiel öffnen, nichts tun, hinausgehen: Davon entsteht nirgends ein neuer Stand und nichts zu entscheiden. Nachgesehen wird auf beiden Geräten, und erst nach einem Abgleich, der wirklich durchkam."""
    def both():
        saves = book(); return {g: (heads(g, saves), peer.zeige("Mia", g)) for g in games}
    as_mia(); before = peer.call("Vorher haben beide Geräte dasselbe", lambda: same_on_both(both())); bad = []
    for g in games:
        open_game(g); shot(f"auf-zu-{g}"); leave()
    until("Mias Seite ist vorn, so legt die App alles ab", lambda: front("MainActivity")); peer.meet("Abgeglichen nach dem letzten Schliessen"); peer.meet("Und noch einmal"); after = both()
    for g in games:
        (old, was), (new, now) = before[g], after[g]; print(f"{g}: vorher {was}; nachher {now}; im Buch des Handys {len(old)}, dann {len(new)}", flush=True)
        if new != old: bad.append(f"{g} auf dem Handy: vorher {[s[:8] for _, s in old]}, nachher {[s[:8] for _, s in new]}")
        if now.shas != was.shas: bad.append(f"{g} drüben: vorher {was}, nachher {now}")
    as_mia(); assert any(len(old) > 1 for old, _ in before.values()) or not find(SECOND, False), "Nach blossem Öffnen gibt es einen zweiten Stand"
    assert not bad, "Nur öffnen und schliessen hat neue Stände erzeugt: " + "; ".join(bad)
