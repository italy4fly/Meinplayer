"""Klotzhafen, Inselretter, Heldenkino und Würfelwelt mit dem Finger, ganz durchgespielt, auf Handy, Fold oder Tablet. Aufruf wie test.py; SPIELE_ORT sagt, welches Gerät es ist (handy, fold, tablet), SPIELE_TEIL, welche Spiele drankommen."""
import ast, math, threading, types
import laden
from laden import *
from wild import *

# child() in laden.py soll mit denselben Massen wischen.
laden.scroll_to = scroll_to
PLACE_NAME = os.environ.get("SPIELE_ORT") or ("fold" if FOLD else "handy")
PART = [t for t in GAMES if GAMES[t] in (os.environ.get("SPIELE_TEIL") or "klotzhafen,inselretter,heldenkino,wuerfelwelt").split(",")]
def density(): return int(re.findall(r"\d+", shell("wm density"))[-1]) / 160
def tap_at(x, y): shell(f"input tap {x:.0f} {y:.0f}")
def picture(title, name): shot(f"{GAMES[title]}-{name}")

# --- Hinein, hinaus und wieder zurück ---

def to_cards():
    """Auf die Seite „Spielen“, egal was vorher war: Die App beginnt neu."""
    shell(f"am force-stop {PKG}"); open_app(); tab("Spielen"); until("Die Spiele liegen da", on_cards)
def enter(title, start=True):
    """Öffnet das Spiel von seiner Karte aus."""
    if not outside(): to_cards()
    at_cards(on_cards); scroll_to(title); tap(title); until(f"{title} ist offen", lambda: front(title) and (find("Los") or find("Tschüss"))); wait(30)
    if start: tap("Los"); wait(40)
def menu_exit(seen):
    """Der Knopf im Menü, der den Tag beendet: in der Würfelwelt heisst er kürzer."""
    return seen.get("Fertig für heute") or ("Meine Inseln" in seen and seen.get("Fertig")) or None
def leave(title):
    """Hinaus nur mit der Zurück-Taste und den Knöpfen, die dann da sind. Höchstens sechsmal zurück, dann muss die Seite „Spielen“ da sein."""
    backs = 0
    for _ in range(12):
        if outside(): break
        seen = sight()
        if "Tschüss" in seen:
            # Bis das Spiel wirklich zu ist, vergehen ein, zwei Sekunden. Ein Zurück gälte dann schon der App und führte von „Spielen“ weiter zum „Start“.
            wait(110); tap_node(seen["Tschüss"]); until(f"{title} schliesst sich", outside, 20); break
        elif n := menu_exit(seen): tap_node(n); wait(20)
        elif front(title): backs += 1; assert backs <= 6, f"Nach sechsmal Zurück noch in {title}"; shell("input keyevent 4"); wait(25)
    until("Zurück auf „Spielen“", on_cards); print(f"ok   {title}: mit {backs}-mal Zurück hinaus", flush=True)
    hush(f"{title} verlassen"); assert pages(title) == 0, f"Von {title} ist noch eine Seite offen"

def same(title, before, what):
    """Dieselbe Seite wie vorher: Alle Knöpfe, die da waren, sind wieder da. Das Radio kommt und geht."""
    want = {n for n in before if not n.startswith("Radio")}; rest = set()
    def back(): nonlocal rest; rest = want - named().keys() if front(title) else want; return not rest
    try: until(f"{title} nach {what}: dieselbe Seite", back, 25)
    except SystemExit: raise AssertionError(f"{title} nach {what}: Es fehlen {sorted(rest)}")
def pause_and_return(title):
    """Home-Taste und über die letzten Apps zurück, dann Bildschirm aus und an."""
    before = set(named()); me = pid(); shell("input keyevent 3"); hush(f"{title}: Home-Taste"); shell("input keyevent 187"); time.sleep(3); w, h = size()
    for x, y in ((.5, .45), (.7, .4), (.35, .4), (.5, .6)):
        if front(title): break
        tap_at(w * x, h * y); time.sleep(2.5)
    if front(title): same(title, before, "Home und den letzten Apps")
    elif outside(): raise AssertionError(f"Über die letzten Apps kommt statt {title} die Seite davor")
    else: note(f"{title}: Die Liste der letzten Apps liess sich auf diesem Emulator nicht bedienen"); shell("input keyevent 4"); enter(title)
    before = set(named()); shell("input keyevent 223"); hush(f"{title}: Bildschirm aus"); shell("input keyevent 224"); shell("wm dismiss-keyguard"); same(title, before, "Bildschirm aus und an"); healthy(me)
def killed(title):
    """Die App verschwindet ohne Vorwarnung: Der Spielstand ist danach derselbe, und es geht auf derselben Seite oder vorn weiter."""
    time.sleep(1); was = checked(title); to_cards(); enter(title, False); assert save(title) == was, f"Der Spielstand hat sich geändert:\n{was[:600]}\n--- jetzt\n{save(title)[:600]}"
    tap("Los"); wait(40); assert front(title); print(f"ok   {title}: alles noch da", flush=True)
def round_trips(title):
    """Fünfmal auf und zu: Was dabei hängen bleibt, sieht man am Speicher. Vorerst nur gemessen."""
    used = []
    for i in range(5): enter(title); leave(title); used.append(memory())
    print(f"SPEICHER {title} nach jedem Schliessen: {used} MB, vom 2. zum 5. {used[4] - used[1]:+d} MB", flush=True); assert max(used) < 900, f"{max(used)} MB sind zu viel"; healthy()
def quick_taps(title):
    """Zweimal schnell auf dieselbe Karte: genau eine Seite, und nach „Los“ spricht die Erzählerin. Nur die Würfelwelt grüsst beim Öffnen und lässt ein Kind, das sie schon kennt, nach „Los“ gleich bauen: Bei ihr muss der Gruss kommen, bevor jemand „Los“ drückt, denn das bricht ihn ab."""
    scroll_to(title); x1, y1, x2, y2 = box(find(title)); at = f"{(x1 + x2) // 2} {(y1 + y2) // 2}"
    def twice(): double(at); until(f"{title} ist offen", lambda: front(title) and find("Los")); time.sleep(2); assert pages(title) == 1, f"{pages(title)} Seiten von {title} sind offen"
    if title == "Würfelwelt": audible(f"{title} beim Öffnen", twice); tap("Los")
    else: twice(); audible(f"{title} nach „Los“", lambda: tap("Los"))
    wait(40); leave(title)
def ears(title):
    """Mit Ton spricht das Spiel, ohne Ton ist nichts zu hören. Was auch geschieht, danach ist der Ton wieder an: Das Spiel merkt ihn sich, und alles Weitere bliebe stumm."""
    try:
        wait(60); tap("Ton aus"); see("Ton an"); hush(f"{title} ohne Ton"); quiet = told(); wait(60); assert told() == quiet, "Ohne Ton spricht die Erzählerin weiter"
        audible(f"{title} mit Ton", lambda: tap("Ton an"), lambda: (tap("Ton aus"), tap("Ton an"))); see("Ton aus")
    finally:
        if n := find("Ton an"): tap_node(n); wait(20)
    assert not told("Erzählerin stumm"), "Ein Satz liess sich nicht abspielen"

# --- Klotzhafen ---

KINDS = dict(s=("Ein Baustein", 1, 1), l=("Ein langer Stein", 2, 1), w=("Ein Fenster", 1, 1), r=("Ein Dach", 1, 1), t=("Ein Leuchtturm", 1, 1), b=("Eine Brücke", 4, 1), g=("Ein Baum", 1, 1), a=("Eine Laterne", 1, 1), k=("Ein Kran", 1, 2), o=("Ein Schiff", 2, 1))
FIRST_WISH = "Wunsch: Magst du mir ein Haus mit einem Fenster bauen?"
def read_town(text):
    """Die Stadt von jetzt steht in der letzten Zeile: Nummer, Art, Farbe, Spalte."""
    rows = [l for l in text.split("\n")[1:] if not l.startswith("weg:")]; return [(int(f[0]), f[1], int(f[2]), int(f[3])) for f in (p.split(",") for p in (rows or [""])[-1].strip().split(";")) if len(f) == 4]
def town(): return read_town(save("Klotzhafen"))
def floors(pieces):
    """Auf welcher Etage jeder Stein liegt, gerechnet wie in Town.settle."""
    high, at = [0] * 14, {}
    for i, k, _, x in pieces:
        if k == "o": continue
        cols = range(x, x + KINDS[k][1]); at[i] = max(high[c] for c in cols)
        for c in cols: high[c] = at[i] + KINDS[k][2]
    return at
class Harbour:
    """Wo die vierzehn Spalten stehen. Dieselbe Rechnung wie Layout in Stage.kt."""
    def __init__(self, bounds=None, d=None):
        self.x, self.y, x2, y2 = bounds or box(until("Der Hafen ist da", lambda: named().get("Hafen"))); d = d or density(); w, h = x2 - self.x, y2 - self.y
        front_ = min(max(h * .145, 44 * d), 100 * d); self.base = math.floor(h - (72 if h / d < 420 else 92) * d - front_ + .5); self.cw = math.floor((w - 12 * d) / 14); self.left = math.floor((w - self.cw * 14) / 2 + .5)
        self.ch = math.floor(min(self.cw * .84, (self.base - 4 * d) / (6 + .8 + 1.06)) + .5); self.front = front_
    def spot(self, col, row): return self.x + self.left + (col + .5) * self.cw, self.y + self.base - (row + .5) * self.ch
def shelf(name):
    """Holt eine Kachel aus dem Regal hervor und tippt sie an. Auf schmalen Bildschirmen lässt es sich schieben."""
    w, _ = size()
    for turn in range(8):
        seen = named(); n = seen.get(name); side = [box(seen[k]) for k in seen if k in [v[0] for v in KINDS.values()] + ["Farbe", "Wegnehmen"]]
        if n is not None and (b := box(n))[0] >= 0 and b[2] <= w and b[2] - b[0] >= .8 * max(q[2] - q[0] for q in side): tap_node(n); time.sleep(.7); return
        y = sum(side[0][1::2]) // 2; a, b = (.8, .25) if turn < 4 else (.25, .8); shell(f"input swipe {w * a:.0f} {y} {w * b:.0f} {y} 500"); time.sleep(1)
    raise AssertionError(f"„{name}“ ist im Regal nicht zu finden, zu sehen sind {texts()}")
def brick(key, col):
    """Wählt einen Stein und tippt in den Himmel über der Spalte. Ist dort kein Platz, nimmt das Spiel den nächsten."""
    before = town(); shelf(KINDS[key][0]); tap_at(*Harbour().spot(col, 3.2)); stored(f"{KINDS[key][0]} steht", lambda: len(now := town()) == len(before) + 1 and now[-1][1] == key or any(p not in before and p[1] == key for p in now)); return town()
def paint(name): shelf("Farbe"); tap("Farbe " + name); time.sleep(.8)
def harbour_menu(name): tap("Pause"); wait(25); tap(name); wait(25)
def stow():
    """Neu anfangen und wieder zurückholen, einmal mit dem Pfeil und einmal aus der Kiste."""
    was = town(); harbour_menu("Neu anfangen"); stored("Die Stadt ist weggeräumt", lambda: not town() and lines("Klotzhafen", "weg")); picture("Klotzhafen", "08-leer"); tap("Rückgängig"); stored("Der Pfeil holt sie zurück", lambda: town() == was)
    harbour_menu("Neu anfangen"); stored("Wieder leer", lambda: not town()); harbour_menu("Alte Stadt"); stored("Aus der Kiste zurück", lambda: [p[1:] for p in town()] == [p[1:] for p in was]); see("Hafen", "Farbe")
def klotzhafen():
    def wishes():
        tap("Idee"); see(FIRST_WISH); picture("Klotzhafen", "03-wunsch"); n = told(); tap(FIRST_WISH); stored("Der Wunsch ist zu hören", lambda: told() > n)
        brick("w", 5); brick("r", 5); until("Der Wunsch ist erfüllt", lambda: not find("Wunsch weglegen")); picture("Klotzhafen", "04-danke"); wait(400)
        tap("Idee"); see("Wunsch weglegen"); tap("Wunsch weglegen"); until("Der Wunsch ist weggelegt", lambda: not find("Wunsch", False))
    def bricks():
        for name, number, keys in (("Gelb", 1, (("s", 3), ("l", 7), ("t", 11), ("b", 9))), ("Blau", 4, (("g", 13), ("a", 12), ("k", 4), ("w", 0))), ("Grün", 2, (("o", 1), ("s", 3), ("r", 3)))):
            paint(name)
            for k, c in keys: brick(k, c)
            assert town()[-1][2] == number or any(p[2] == number for p in town()), f"Nichts ist {name}"
        assert {p[1] for p in town()} == set(KINDS), f"Es fehlen Steine: {set(KINDS) - {p[1] for p in town()}}"; picture("Klotzhafen", "05-gebaut")
    def undo_and_take():
        was = town(); brick("s", 6); tap("Rückgängig"); stored("Ein Schritt zurück", lambda: town() == was); at = floors(was); p = next(p for p in reversed(was) if p[1] in "ga" and p[3] >= 11)
        shelf("Wegnehmen"); h = Harbour(); tap_at(*h.spot(p[3], at[p[0]])); stored("Weggenommen", lambda: len(town()) == len(was) - 1); picture("Klotzhafen", "06-wegnehmen"); tap("Rückgängig"); stored("Wieder da", lambda: town() == was); shelf("Ein Baustein")
    def rest():
        tap("Kiro läuft"); wait(60); tap("Pause"); wait(25); see("Weiterbauen", "Fertig für heute", "Wellen an", "Neu anfangen"); picture("Klotzhafen", "07-menue"); tap("Wellen an"); wait(20)
        if not find("Wellen aus"): tap("Pause"); wait(25)
        see("Wellen aus"); stored("Die Wellen sind zu hören", lambda: tracks() and (time.sleep(3) or tracks())); tap("Wellen aus"); wait(20)
        if find("Weiterbauen"): tap("Weiterbauen")
    def night():
        harbour_menu("Fertig für heute"); see("Weiterbauen", "Tschüss"); wait(150); picture("Klotzhafen", "09-nacht"); tap("Weiterbauen"); see("Hafen", "Farbe")
    enter("Klotzhafen", False); picture("Klotzhafen", "01-start"); tap("Los"); wait(40); picture("Klotzhafen", "02-leer")
    return [("Wunsch hören, erfüllen und weglegen", wishes), ("Alle zehn Steine in drei Farben", bricks), ("Rückgängig und wegnehmen", undo_and_take), ("Kiro, Menü und Wellen", rest), ("Ton aus und an", lambda: ears("Klotzhafen")), ("Neu anfangen und zurückholen", stow), ("Gute Nacht und aufwachen", night)]

# --- Inselretter ---

ARROWS = dict(UP="Nach oben", DOWN="Nach unten", LEFT="Nach links", RIGHT="Nach rechts", TAKE="Aufladen")
def tiles(text): return [g for t in text.split() for g in [t.split(":")[0]] * int(t.split(":")[1])]
def read_trip(text):
    """Die Zeile „fahrt:“ aus Save.kt; gleiche Pfeile hintereinander sind hier einzeln."""
    q = text.split("|"); return dict(at=int(q[0]), crew=q[1].split(","), plans=[tiles(p) for p in q[2].split("/")], rest=tiles(q[3]), active=int(q[4]), chosen=q[5] == "true") if len(q) > 5 else None
def trip(): return read_trip(line("Inselretter", "fahrt"))
def helped(): return [int(n) for n in line("Inselretter", "geholfen").split(",") if n]
def lay(want):
    """Legt das Band so, wie es sein soll. Was schon stimmt, bleibt liegen."""
    for _ in range(16):
        t = trip(); have = t["plans"][t["active"]]
        if not t["rest"] and have == want[:len(have)]: break
        tap("Kachel wegnehmen"); time.sleep(.6)
    add = want[len(have):]
    if add: press_all(*(ARROWS[g] for g in add))
    stored("Auf dem Band: " + " ".join(want), lambda: (t := trip())["plans"][t["active"]] == want and not t["rest"])
def crew(name=None):
    """Helfer wählen, falls das Spiel danach fragt."""
    until("Karte der Insel", lambda: find("Fertig gewählt") or find("Losfahren")); wait(20)
    if name and "Fertig gewählt" not in sight(): tap("Helfer wechseln"); wait(20)
    if name: tap(name); wait(10)
    if "Fertig gewählt" in sight(): tap("Fertig gewählt"); wait(20)
    see("Losfahren")
def first_mission():
    """Der erste Einsatz, fertig geplant bis vor das Losfahren, egal welche Seite zuletzt offen war."""
    if not front("Inselretter"): enter("Inselretter")
    for _ in range(12):
        seen = sight(); t = trip()
        if ("Losfahren" in seen or "Fertig gewählt" in seen or "Nochmals" in seen) and t and t["at"] == 0: break
        n = next((v for k, v in seen.items() if k.startswith("Einsatz 1: ")), None) or seen.get("Einsätze") or seen.get("Vorige Seekarte") or seen.get("Zur Heimatinsel"); assert n is not None, f"Kein Weg zum ersten Einsatz: {sorted(seen)}"; tap_node(n); wait(25)
    if "Nochmals" in sight(): wait(30); tap("Nochmals")
    crew(); lay(["RIGHT", "RIGHT"])
def drive(what, secs=150): tap("Losfahren"); until(what, lambda: find("Nochmals"), secs); wait(50)
def board(w, h, left, radio):
    """Wo beim Malen die Felder liegen, in dp, für ein Fenster im Querformat; dieselbe Rechnung wie Layout.field(BUILD). [left] ist der linke Rand des Knopfs „Spielen“."""
    low = h < 480; half = not low and w < 600; m = 8 if low or half else 14; round_ = 64 if low else 68
    # Das Radio nimmt der Insel nur unten Platz weg, nie links.
    x = m + round_ + 8 if low else m; high = (h - (12 + 72) - 6 if radio and not low else h - m) - m; wide = left - x - 12
    u = min(wide / 8.2, high / (5 * .8 + .86)); return u, x + (wide - 8 * u) / 2, m + (high - 4.86 * u) / 2 + .52 * u
def stroke_isle(radio, cells, brush, secs=5):
    """Malt mit einem Pinsel und schaut in der Datei, ob genau diese Felder anders sind."""
    seen = named(); x0, y0, x2, y2 = box(seen["Insel"]); d = density(); u, x, y = board((x2 - x0) / d, (y2 - y0) / d, (box(seen["Spielen"])[0] - x0) / d, radio); before = line("Inselretter", "insel"); tap_node(seen[brush]); time.sleep(.8)
    for c, r in cells: tap_at(x0 + (x + (c + .5) * u) * d, y0 + (y + (r + .5) * .8 * u) * d); time.sleep(.8)
    end = time.time() + secs
    while time.time() < end:
        now = line("Inselretter", "insel")
        if now != before and now: return before, now
        time.sleep(.4)
    return before, ""
def changed(before, now):
    """Welche Felder ein Strich verändert hat, als Spalte und Reihe."""
    a, b = (t.split("|")[1] if "|" in t else "........" "..####.." "..S###.." "..####.." "........" for t in (before, now)); return {(i % 8, i // 8) for i, (p, q) in enumerate(zip(a, b)) if p != q}
def inselretter():
    T = "Inselretter"
    def first():
        see("Tamo", "Runa", "Jorin", "Nelja"); picture(T, "02-helfer"); crew()
        # Das Leuchten des Hinweises steht in keinem Knopf: Hier zählt nur, dass er spricht, und dass der Weg, den er beim ersten Tier zeigt, ankommt.
        n = told(); tap("Hinweis"); stored("Der Hinweis spricht", lambda: told() > n); picture(T, "03-hinweis"); note("Inselretter: Welche Kachel der Hinweis erhellt, ist nur auf dem Bild inselretter-03-hinweis zu sehen")
        lay(["RIGHT", "RIGHT"]); drive("Das erste Tier ist erreicht"); stored("Dem ersten Tier ist geholfen", lambda: 0 in helped()); picture(T, "04-freude")
    def again():
        first_mission(); tap("Losfahren"); n = until("Er fährt", lambda: find("Anhalten")); tap_node(n); wait(20)
        # Die Fahrt dauert nur wenige Sekunden, und schon der Blick auf den Knopf kostet davon.
        if find("Losfahren"): assert trip()["plans"][0] == ["RIGHT", "RIGHT"], "Nach dem Anhalten fehlt der Plan"
        else: note("Inselretter: Die Fahrt war vorbei, bevor das Anhalten dran war")
        if find("Losfahren"): drive("Nach dem Anhalten doch angekommen")
    def second():
        go_on_to(1); crew(); lay(["RIGHT", "UP"]); tap("Losfahren"); stored("Vor dem Hindernis bleibt er stehen, der gute Teil bleibt liegen", lambda: (t := trip()) and t["plans"][0] == ["RIGHT"] and t["rest"] == ["UP"], 90); wait(30); picture(T, "05-hindernis")
        tap("Rückgängig"); stored("Rückgängig bringt den ganzen Plan", lambda: (t := trip())["plans"][0] == ["RIGHT", "UP"] and not t["rest"]); lay(["RIGHT", "RIGHT", "UP", "RIGHT", "RIGHT"]); picture(T, "06-plan"); drive("Auch der zweite Einsatz klappt"); stored("Zwei Tieren geholfen", lambda: {0, 1} <= set(helped()))
    def go_on_to(n):
        """Von der Freude oder der Seekarte zum Einsatz [n]."""
        if find("Nochmals") and (t := trip()) and t["at"] + 1 == n: tap("Weiter"); stored(f"Einsatz {n + 1}", lambda: (t := trip()) and t["at"] == n); return
        for _ in range(4):
            if find("Vorige Seekarte") or find("Einsätze"): break
            tap("Zur Heimatinsel"); wait(25)
        if find("Einsätze"): tap("Einsätze"); wait(25)
        for _ in range(6):
            if find(f"Einsatz {n + 1}: ", False): break
            tap("Vorige Seekarte"); wait(20)
        picture(T, "07-seekarte"); tap(f"Einsatz {n + 1}: ", False); stored(f"Einsatz {n + 1}", lambda: (t := trip()) and t["at"] == n); wait(20)
    def two():
        go_on_to(26); crew(); t = trip(); assert sorted(t["crew"]) == ["BADGER", "IBEX"], f"Unterwegs sind {t['crew']}"
        for who, name, way in (("BADGER", "Runa", ["RIGHT"] * 2), ("IBEX", "Jorin", ["UP"] + ["RIGHT"] * 6)):
            tap(f"Weg von {name}"); wait(10); assert (t := trip())["crew"][t["active"]] == who; lay(way[:-1]) if who == "BADGER" else lay(way)
            # Die Mal-Kachel macht aus einem Pfeil zwei.
            if who == "BADGER": tap("Mehrmals"); stored("Zweimal nach rechts", lambda: trip()["plans"][trip()["active"]] == way)
        picture(T, "08-zwei"); drive("Zu zweit angekommen", 240); stored("Dem Lamm ist geholfen", lambda: 26 in helped())
    def own():
        for _ in range(4):
            if find("Meine Inseln"): break
            tap("Zur Heimatinsel"); wait(25)
        radio = find("Radio an") is not None or find("Radio aus") is not None; tap("Meine Inseln"); see("Wiese", "Ein Tier, das Hilfe braucht", "Spielen"); wait(25)
        before, now = stroke_isle(radio, [(6, 2)], "Wiese")
        # Liegt das Radio anders, als es auf der Heimatinsel aussah, ist mehr oder weniger Platz, und die Felder stehen woanders.
        if changed(before, now) != {(6, 2)}: print("Getroffen:", changed(before, now), "statt (6, 2)"); tap("Rückgängig") if now else None; wait(10); radio = not radio; before, now = stroke_isle(radio, [(6, 2)], "Wiese")
        for brush, cell in (("Wiese", (6, 2)), ("Ein Baum", (3, 1)), ("Ein Felsen", (4, 1)), ("Ein Haus", (3, 3))):
            if brush != "Wiese": before, now = stroke_isle(radio, [cell], brush)
            assert now and changed(before, now) == {cell}, f"{brush} sollte auf Feld {cell} landen, verändert sind {changed(before, now) if now else 'keine'}"; print("ok  ", brush, cell, flush=True)
        _, now = stroke_isle(radio, [(5, 2)], "Ein Tier, das Hilfe braucht"); animals = [a.split(",") for a in now.split("|")[2].split(";") if a] if now else []; assert [a[1] for a in animals] == ["21"], f"Das Tier steht nicht auf Feld 21: {animals}"; picture(T, "09-eigene")
        tap("Spielen"); crew(); lay(["RIGHT"] * 3); drive("Auf der eigenen Insel angekommen"); picture(T, "10-eigene-freude"); tap("Zur Heimatinsel"); see("Weglegen", "Ändern", "Spielen"); wait(20)
        tap("Weglegen"); stored("Die Insel liegt in der Kiste", lambda: lines(T, "kiste") and not lines(T, "insel")); wait(20); tap("Rückgängig"); stored("Sie ist wieder da", lambda: lines(T, "insel") and not lines(T, "kiste")); see("Eigene Insel 1"); picture(T, "11-regal")
    enter(T, False); picture(T, "01-start"); tap("Los"); wait(40)
    return [("Die erste Rettung", first), ("Nochmals, und unterwegs anhalten", again), ("Einsatz 2 mit Hindernis", second), ("Zwei Helfer", two), ("Eine eigene Insel", own), ("Ton aus und an", lambda: ears(T))]

# --- Heldenkino ---

def heroes():
    """Die Helden aus Save.kt: nur, was hier geprüft wird."""
    return [dict(hair=q[4], cape=q[9], emblem=q[11], drawing=q[12], power=q[14], name=int(q[15]), suit=q[7]) for q in (l.split(",") for l in lines("Heldenkino", "held")) if len(q) > 15]
def films(): return [dict(shown=q[1] == "1", panels=[p.split(".") for p in q[2].split("/")]) for q in (l.split("|") for l in lines("Heldenkino", "film")) if len(q) > 2]
def called(n): return ("Sonnen", "Monden", "Wolken", "Wellen", "Sternen", "Blumen", "Funkel", "Wirbel")[n // 6] + ("flitz", "hupf", "herz", "tanz", "pfiff", "knopf")[n % 6]
def choose(area, option=None):
    """Öffnet einen Bereich und wählt ein Bild daraus. Sechs liegen auf einem Blatt, die übrigen auf den nächsten."""
    tap(area); wait(12)
    if option is None: return
    for _ in range(9):
        if find(option): tap(option); wait(12); return
        tap("Mehr zeigen"); wait(12)
    raise AssertionError(f"„{option}“ gibt es bei „{area}“ nicht")
def rolling(seen):
    """Der Film läuft: Dann ist die ganze Leinwand ein einziger Knopf, der ihn anhält. „Pause“ heisst auch der Mond im Foyer, aber dort liegen noch andere."""
    return "Pause" in seen and not seen.keys() & {"Film ab", "Film anschauen", "Film machen", "Weiter", "Ton aus", "Ton an"}
def running(): until("Der Film läuft", lambda: rolling(named()))
def whole_film(what, pictures=False):
    """Vom ersten Bild bis zum Plakat. Je Bild gut fünf Sekunden auf einem echten Gerät."""
    running()
    if pictures: wait(320); picture("Heldenkino", "07-film"); wait(500); picture("Heldenkino", "08-film")
    to_the_end(what)
def to_the_end(what):
    def over():
        seen = named()
        assert "Film ab" not in seen, f"{what}: Statt beim Plakat ist das Kind wieder beim Comic"
        if "Aufhören" in seen: print("Der Film steht, es geht weiter"); tap_node(seen["Weiter"])
        return "Film anschauen" in seen
    until(what, over, 420); wait(25)
def comic(deeds):
    """Die leeren Bilder bekommen etwas, das passiert."""
    for n, deed in deeds: tap(f"Bild {n}"); wait(10); choose("Was passiert?", deed)
def foyer(): tap("Ins Foyer"); see("Heldenwerkstatt"); wait(20)
def to_comic():
    """An den Comic, egal wo man ist."""
    if not find("Film machen"): foyer()
    tap("Film machen"); see("Film ab", "Bild 3"); wait(20)
def a_film():
    """An einen Film, der etwas erzählt, egal in welchem Raum das Spiel gerade steht: Notfalls entstehen Held und Film neu. Zurück kommt der Knopf, der ihn startet."""
    for _ in range(10):
        seen = sight()
        if "Tschüss" in seen: break
        if "Film anschauen" in seen: return seen["Film anschauen"]
        if "Film ab" in seen: comic(((1, "Trösten"),)); return until("„Film ab“", lambda: find("Film ab"))
        n = next((seen[k] for k in ("Aufhören", "Film machen", "Fertig", "Neuer Film", "Weiter", "Ins Foyer") if k in seen), None)
        if n is None: shell("input keyevent 4")
        else: tap_node(n)
        wait(25)
    raise AssertionError(f"Kein Weg zu einem Film, zu lesen ist {texts()}")
def long_film():
    """So lang, wie ein Film sein kann: vier Bilder, und in jedem geschieht etwas. Auf dem langsamen Fold läuft er gut eine Minute. Danach ist der Comic offen."""
    a_film()
    if "Film anschauen" in sight(): wait(20); tap("Ändern"); see("Film ab"); wait(20)
    if "Bild 4" not in sight(): tap("Neues Bild"); see("Bild 4"); wait(20)
    comic(((1, "Hallo sagen"), (2, "Trösten"), (3, "Etwas flicken"), (4, "Hallo sagen"))); stored("Vier Bilder erzählen etwas", lambda: any(len(f["panels"]) == 4 and all(p[5] != "-1" for p in f["panels"]) for f in films()))
def heldenkino():
    T = "Heldenkino"
    def hero():
        see("Die Haare", "Der Umhang", "Die Heldenkraft"); picture(T, "02-werkstatt")
        for area, option in (("Die Haare", "Zwei Zöpfe"), ("Der Umhang", "Ein langer Umhang"), ("Die Heldenkraft", "Die Lichtkraft")): choose(area, option); wait(60)
        h = stored("Der Held hat Haare, Umhang und Kraft", lambda: heroes() and (h := heroes()[-1]) and (h["hair"], h["cape"], h["power"]) == ("3", "1", "1") and h); print("Held:", h); picture(T, "03-held")
    def sign():
        choose("Das Zeichen", "Dein eigenes Zeichen"); see("Maltisch"); wait(20); drawn = [heroes()[-1]["drawing"]]; x1, y1, x2, y2 = box(named()["Maltisch"]); cell = lambda c, l: f"{x1 + (c + .5) * (x2 - x1) / 10:.0f} {y1 + (l + .5) * (y2 - y1) / 8:.0f}"
        for a, b in (((1, 1), (4, 1)), ((1, 3), (1, 6)), ((3, 5), (4, 7))): shell(f"input swipe {cell(*a)} {cell(*b)} 600"); stored("Ein Strich", lambda: heroes()[-1]["drawing"] != drawn[-1]); drawn.append(heroes()[-1]["drawing"])
        picture(T, "04-maltisch"); tap("Rückgängig"); stored("Der dritte Strich ist weg, als Ganzes", lambda: heroes()[-1]["drawing"] == drawn[2]); tap("Fertig"); see("Die Haare"); wait(20); tap("Fertig"); see("Film machen", "Kraft zeigen"); wait(20); tap("Kraft zeigen"); wait(30); picture(T, "05-karte")
    def story():
        to_comic(); comic(((1, "Hallo sagen"), (2, "Trösten"), (3, "Ein Fest"))); deeds = lambda: [p[5] for p in films()[-1]["panels"]]; stored("Drei Bilder erzählen etwas", lambda: films() and deeds() == ["0", "3", "10"])
        tap("Bilder tauschen"); wait(10); tap("Bild 1"); stored("Bild 1 und 3 sind vertauscht", lambda: deeds() == ["10", "3", "0"]); was = films()[-1]["panels"]; tap("Überraschung"); stored("Der Würfel ändert das Bild", lambda: films()[-1]["panels"] != was); picture(T, "06-comic")
    def first_night():
        if not find("Film ab"): to_comic(); comic(((1, "Trösten"),))
        n = find("Film ab"); x1, y1, x2, y2 = box(n); at = f"{(x1 + x2) // 2} {(y1 + y2) // 2}"; double(at); wait(40); seen = sight(); assert "Film ab" not in seen, "Der Film hat nicht begonnen"; assert "Aufhören" not in seen, "Der zweite schnelle Tipp hält den Film gleich wieder an"
        whole_film("Das Plakat hängt", True); stored("Der Film ist gezeigt", lambda: films()[-1]["shown"]); picture(T, "09-plakat")
    def other_suit():
        foyer(); tap("Heldenwerkstatt"); wait(25); tap(called(heroes()[-1]["name"])); see("Kraft zeigen"); wait(20); tap("Ändern"); see("Der Anzug"); wait(20); choose("Der Anzug", "Ein Ringelanzug"); stored("Neuer Anzug", lambda: heroes()[-1]["suit"] == "1")
        tap("Fertig"); see("Film machen"); wait(20); foyer(); tap("Meine Filme"); see("Neuer Film"); wait(20); picture(T, "10-filme"); quiet = {"Neuer Film", "Ins Foyer", "Ton aus", "Ton an", "Rückgängig", "Mehr zeigen", "Radio an", "Radio aus"}
        reel = next(n for k, n in named().items() if k not in quiet and n.get("content-desc") and n.get("clickable") == "true"); tap_node(reel); see("Film anschauen", "Ändern"); wait(20); picture(T, "11-wieder")
    enter(T, False); picture(T, "01-start"); tap("Los"); wait(40)
    return [("Ein Held mit Haaren, Umhang und Kraft", hero), ("Ein eigenes Zeichen", sign), ("Ein Comic mit drei Bildern", story), ("Der ganze Film", first_night), ("Der Held zieht sich um", other_suit), ("Ton aus und an", lambda: ears(T))]

# --- Würfelwelt: nur, was test_wuerfelwelt.py nicht schon prüft. Seine Griffe werden mitbenutzt. ---

def borrowed(path):
    """Alles, was vor dem ersten Griff zur App steht: Einbindungen, Namen, Klassen und Funktionen."""
    body = ast.parse(open(path, encoding="utf-8").read()).body; stop = next((i for i, n in enumerate(body) if i and isinstance(n, ast.Expr)), len(body)); m = types.ModuleType("wuerfelwelt_griffe"); m.__file__ = path
    exec(compile(ast.Module(body[:stop], []), path, "exec"), m.__dict__); gone = {"Picture", "now", "hold", "touch", "build", "look", "menu", "chosen", "NAMES"} - m.__dict__.keys(); assert not gone, f"In {path} fehlen die Griffe {gone}"; return m
W = borrowed(os.path.join(os.path.dirname(os.path.abspath(__file__)), "test_wuerfelwelt.py"))
W.NAMES.update(O="Ein oranger Würfel", g="Ein Fenster aus Glas", i="Gebrannte Ziegel")
def look():
    """Wie look() dort, aber ohne anzunehmen, dass das Regal noch dasselbe zeigt: In einem Plan liegt nur, was er braucht, und die Hand steht erst nach dem nächsten Griff in der Datei."""
    wait(120); W.hold("-"); W.hold(at_hand())
def at_hand():
    """Der erste Würfel, der gerade im Regal liegt."""
    seen = until("Im Regal liegt etwas", lambda: (d := named()).keys() & set(W.NAMES.values()) and d); return next(k for k, v in W.NAMES.items() if v in seen)
W.look = look
def free_isle():
    """Zurück zum freien Bauen, egal welche Seite zuletzt offen war."""
    for _ in range(4):
        seen = sight()
        if "Baupläne" in seen: return
        n = next((seen[k] for k in ("Mumpel, überspringen", "Plan verlassen", "Zurück zur Insel", "Weiter") if k in seen), None); assert n is not None, f"Kein Weg zur Insel: {sorted(seen)}"; tap_node(n); wait(25)
def open_plan(title, name):
    free_isle(); tap("Baupläne"); wait(25)
    for _ in range(8):
        if find("Bauplan " + title): break
        tap("Nächste Pläne"); wait(20)
    tap("Bauplan " + title); until(f"Der Plan „{title}“ ist offen", lambda: (s := W.now()).busy and s.site and s.site[0] == name); wait(200); look()
def turned(x, y, rot): return ((x, y), (y, 15 - x), (15 - x, 15 - y), (15 - y, x))[rot]
def place(cell, key):
    """Setzt einen Würfel des Plans an seinen Platz, siehe Site in Model.kt."""
    s = W.now(); _, x, y, z, rot = s.site; W.hold(key) if s.hand != key else None; W.touch("Im Plan", turned(x + cell[0], y + cell[1], rot) + (z + cell[2],), key)
def anywhere(key):
    """Irgendein freier Platz, den man gerade sieht, auf welchem Boden auch immer."""
    W.hold(key); s = W.now()
    for x, y in sorted(((x, y) for x in range(16) for y in range(16)), key=lambda c: math.dist(c, (s.x, s.y))):
        z = s.top(x, y)
        if 0 < z < 14 and s.world[x, y, z - 1] != "w" and W.PIC.inside(W.PIC.point(s, x, y, z)) and W.PIC.meets(s, x, y, z) == (x, y, z - 1): return W.touch("Ein Würfel steht", (x, y, z), key, top=True)
    raise AssertionError("Auf dieser Insel ist kein freier Platz zu sehen")
def wuerfelwelt():
    T = "Würfelwelt"
    def waiting():
        open_plan("Kleiner Turm", "turm"); picture(T, "03-plan"); place((0, 0, 0), "t"); place((0, 0, 1), "t"); tap("Plan verlassen"); see("Baupläne"); wait(20)
        open_plan("Treppe", "treppe"); place((0, 0, 0), "t"); stored("Der Turm wartet", lambda: any("|turm," in l for l in lines(T, "warte"))); picture(T, "04-zweiter-plan"); tap("Plan verlassen"); see("Baupläne"); wait(20)
        open_plan("Kleiner Turm", "turm"); stored("Jetzt wartet die Treppe", lambda: any("|treppe," in l for l in lines(T, "warte"))); place((0, 0, 2), "t"); place((0, 0, 3), "R"); until("Der Turm steht, die Treppe wartet weiter", lambda: "turm" in W.now().done and any("|treppe," in l for l in lines(T, "warte"))); wait(60); picture(T, "05-turm")
    def workshop():
        free_isle(); tap("Werkstatt"); see("Säge", "Ofen", "Farbtopf"); wait(25)
        for what, key, clicks in (("Glas aus dem Ofen", "g", ("Feiner Sand", "Ofen")), ("Ziegel aus dem Ofen", "i", ("Weiche Erde", "Ofen")), ("Orange aus dem Topf", "O", ("Roter Tropfen", "Gelber Tropfen"))):
            def made():
                if key in W.now().stock: return True
                # Solange noch etwas in Arbeit ist, nimmt die Werkstatt nichts an.
                press_all(*clicks); wait(40)
            until(what, made, 90); wait(200)
        picture(T, "06-werkstatt"); tap("Zurück zur Insel"); see("Drehen"); wait(20)
    def cat():
        open_plan("Katze", "katze"); before = W.now().world; [place((x, 0, 0), "O") for x in range(4)]; place((4, 0, 0), "O"); until("Das Rechenblatt kommt", lambda: find("Mumpel, überspringen")); wait(20); picture(T, "07-katze"); tap("Mumpel, überspringen"); see("Plan verlassen"); wait(20)
        tap("Vorbild"); wait(25); picture(T, "08-vorbild"); tap("Vorbild"); wait(20); tap("Plan verlassen"); see("Baupläne"); assert W.now().world != before
    def beach():
        free_isle(); W.menu("Meine Inseln"); see("Neue Insel", "Insel 1"); n = len(lines(T, "insel")); wait(25); tap("Neue Insel"); see("Wieseninsel", "Stille Bucht", "Berginsel"); wait(25); tap("Stille Bucht"); stored("Eine zweite Insel", lambda: len(lines(T, "insel")) == n + 1); see("Drehen"); wait(40); look(); anywhere("B"); picture(T, "09-strand")
        W.menu("Meine Inseln"); see("Insel weglegen"); wait(25); tap("Insel weglegen"); stored("Sie liegt in der Kiste", lambda: lines(T, "kiste") and len(lines(T, "insel")) == n); wait(25); tap("Insel zurückholen"); stored("Und ist wieder da", lambda: not lines(T, "kiste") and len(lines(T, "insel")) == n + 1); picture(T, "10-inseln"); tap("Insel 1"); see("Drehen"); wait(30)
    def quiet():
        free_isle(); W.menu("Ton aus"); wait(20)
        try: hush("Würfelwelt ohne Ton"); shell("input keyevent 4") if find("Meine Inseln") else None; wait(20); n = told(); tap("Schaufel"); wait(60); assert told() == n, "Ohne Ton spricht die Erzählerin weiter"
        except (SystemExit, AssertionError):
            # Das Spiel merkt sich den Ton: Bliebe er aus, wäre auch alles Weitere stumm.
            if find("Ton an"): tap("Ton an")
            else: W.menu("Ton an")
            raise
        W.menu("Ton an"); wait(20); shell("input keyevent 4") if find("Meine Inseln") else None; wait(20); audible("Würfelwelt mit Ton", lambda: W.hold(at_hand()), lambda: (tap("Schaufel"), W.hold(at_hand())))
    enter(T, False); picture(T, "01-start"); tap("Los"); wait(60); W.PIC = W.Picture(); picture(T, "02-insel")
    return [("Ein zweiter Plan, während der erste wartet", waiting), ("Ofen und Farbtopf", workshop), ("Plan mit Rahmen: die Katze", cat), ("Eine neue Insel am Strand", beach), ("Ton aus und an", quiet)]

# --- Ein ganzer Abend ---

def evening(title, activity, keep, busy_with):
    """Noch drei Minuten und zwanzig Sekunden: Der Satz kommt, es dämmert, die angefangene Sache wird fertig, dann ist Nacht und die Karte schläft. [busy_with] fängt die Sache immer wieder an, und es zählt zugleich als Spielen. [activity] ist zu sehen, solange sie läuft und nicht abgebrochen werden darf; None heisst, dass es der Film ist, siehe rolling(); [keep], wenn sie fertig ist.
    Der Satz steht höchstens sechzehn Sekunden da und geht mit dem nächsten Tipp weg. Bis er zu sehen war, schaut der Test darum nur hin; erst wenn er lange ausbleibt, spielt er weiter, denn nach anderthalb Minuten ohne Tipp steht die Zeit."""
    nearly_over(200); to_cards(); enter(title); said = busy = calm = dusk = False; end = time.time() + 14 * 60; last = time.time()
    with Photos(f"abend-{GAMES[title]}") as photos:
        while True:
            assert time.time() < end, f"Nach 14 Minuten ist es in {title} noch nicht Nacht. Satz gesehen: {said}, zuletzt: {texts()}"; seen = named(photos.look())
            # Ein misslungener Blick sagt nichts: weder dass der Film läuft noch dass der Satz fehlt.
            if not seen: time.sleep(.2); continue
            if not said and any(SOON[title] in t for t in seen): said = True; last = 0; print("ok   Der Satz vom Feierabend steht da", flush=True); picture(title, "20-feierabend"); photos.enough()
            if "Tschüss" in seen: break
            done = any(k in seen for k in keep); running = (activity in seen if activity else rolling(seen)) and not done
            if running: busy, calm = True, False
            elif busy and done: calm = True
            if not running and time.time() - last > (20 if said else 75):
                last = time.time()
                try: busy_with()
                except (SystemExit, AssertionError):
                    if "Tschüss" not in sight():
                        # Wird es mitten im Tippen Nacht, kann der nächste Tipp schon „Tschüss“ treffen. Dann muss das Spiel beim Hineinschauen schlafen; am Tag wäre es von selbst zugegangen.
                        if not (said and outside()): raise
                        enter(title, False); assert "Tschüss" in sight(), f"{title} ging zu, obwohl es noch nicht Nacht war"; print("ok   Der letzte Tipp traf schon „Tschüss“, das Spiel schläft", flush=True)
            if said and not dusk and running: picture(title, "21-daemmerung"); dusk = True
            time.sleep(1.5 if said else .2)
        assert said, "Es wurde Nacht, ohne dass der Satz vom Feierabend zu sehen war"
    # Zwischen dem Ende und der Nacht liegen nur vier Sekunden: Hat der Blick sie verpasst, ist nichts bewiesen.
    if busy and not calm: note(f"{title}: Ob die Nacht gewartet hat, bis die Sache fertig war, war nicht zu sehen")
    if not busy: note(f"{title}: Am Abend war nie etwas im Gang, das hätte fertig werden müssen")
    assert "Weiterspielen" not in sight(), "Nach Feierabend lässt sich noch weiterspielen"; wait(200); picture(title, "22-nacht"); tap("Tschüss"); until("Zurück bei den Spielen", outside); scroll_to(ASLEEP[title], False); picture(title, "23-karte-schlaeft"); unlimited(); to_cards(); healthy()
def evening_film():
    """Der Film entsteht vor dem Abend, damit in den drei Minuten wirklich einer läuft."""
    enter("Heldenkino"); a_film(); evening("Heldenkino", None, ("Film anschauen", "Film ab"), lambda: tap_node(a_film()))
def evening_drive(): first_mission(); time.sleep(1); evening("Inselretter", "Anhalten", ("Losfahren", "Nochmals", "Fertig gewählt"), lambda: (first_mission(), tap("Losfahren")))

# --- Nur auf einem Gerät ---

def folded(title, during, after, name, at_once=lambda which: None):
    """Klappt zu, während etwas noch läuft, und wieder auf. Danach stimmt [after]. [during] sucht zuerst in Ruhe, was es braucht, und gibt zurück, was während des Klappens geschieht: Ein Blick dauert hier länger als das Klappen, und der Finger träfe sonst ein Fenster, das es nicht mehr gibt. [at_once] schaut hin, sobald das Spiel nach dem Klappen vorn liegt, noch vor dem Bild."""
    me = pid()
    for a, b, which in ((180, 0, "zu"), (0, 180, "offen")):
        t = threading.Thread(target=during(), daemon=True); t.start(); time.sleep(.6); swing(a, b); t.join(60)
        if not front(title): print("Das Spiel liegt nach dem Klappen nicht mehr vorn"); open_front(); assert front(title) or outside(), f"Nach dem Klappen ({which}) ist die App weg"
        if not front(title): enter(title)
        at_once(which); picture(title, f"{name}-{which}"); after(); healthy(me)
def fold_harbour():
    enter("Klotzhafen"); brick("s", 4)
    def drag(): n = named().get("Ein Fenster"); b = box(n) if n else None; w, h = size(); return lambda: shell(f"input swipe {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2} {w // 2} {h // 3} 3000") if b else None
    folded("Klotzhafen", drag, lambda: (checked("Klotzhafen"), brick("s", 6)), "12-klappen")
def fold_isles():
    first_mission()
    def ride(): n = named(); k = n.get("Losfahren"); return lambda: tap_node(k) if k else None
    def arrived(): until("Auch nach dem Klappen angekommen", lambda: find("Nochmals") or (n := find("Losfahren")) and tap_node(n), 150); wait(50); tap("Nochmals"); crew(); lay(["RIGHT", "RIGHT"])
    folded("Inselretter", ride, arrived, "12-klappen")
def fold_cinema():
    enter("Heldenkino"); long_film(); after = {}
    def again(): tap_node(until("Ein Film wartet", lambda: (d := named()).get("Film anschauen") or d.get("Film ab"))); running(); return lambda: None
    def state(which):
        """Ein Film, der beim Klappen schon fertig war, hat das Klappen nicht überstanden, sondern verpasst."""
        end = time.time() + 30
        while which not in after and time.time() < end:
            seen = named(); after.update({which: s} if (s := "läuft noch" if rolling(seen) else "ist angehalten" if "Aufhören" in seen else "ist schon zu Ende" if "Film anschauen" in seen else None) else {})
        print(f"Der Film gleich nach dem Klappen ({which}):", after.get(which, "nicht zu erkennen"), flush=True)
    folded("Heldenkino", again, lambda: to_the_end("Der Film ist nach dem Klappen ganz zu Ende gelaufen"), "12-klappen", state)
    missed = [f"{which}: {after.get(which, 'nicht zu erkennen')}" for which in ("zu", "offen") if after.get(which) not in ("läuft noch", "ist angehalten")]
    if missed: note("Heldenkino: Ob ein laufender Film das Klappen übersteht, ist nicht " + ("bewiesen" if len(missed) == 2 else "in beide Richtungen bewiesen") + ". Gleich nach dem Klappen war er " + ", ".join(missed))
    # Der Strich: Der Finger malt noch, während sich das Fenster ändert.
    tap("Ins Foyer"); wait(25); tap("Heldenwerkstatt"); wait(25); tap(called(heroes()[-1]["name"])); wait(25); tap("Ändern"); wait(25); choose("Das Zeichen"); tap("Zeichen malen"); see("Maltisch"); wait(20)
    def stroke(): n = named().get("Maltisch"); b = box(n) if n else None; return lambda: shell(f"input swipe {b[0] + 20} {b[1] + 20} {b[2] - 20} {b[3] - 20} 3000") if b else None
    folded("Heldenkino", stroke, lambda: (checked("Heldenkino"), see("Maltisch")), "13-strich")
def fold_cubes():
    enter("Würfelwelt"); W.PIC = W.Picture(); W.look()
    def tap_isle(): w, h = size(); return lambda: shell(f"input swipe {w // 2} {h // 2} {w // 2 + 200} {h // 2} 2500")
    def still(): W.PIC = W.Picture(); W.look(); W.hold("B"); W.build()
    folded("Würfelwelt", tap_isle, still, "12-klappen")
def upright():
    """Aufgeklappt und hochkant: Jeder Knopf des Menüs und die Wunschkarte liegen ganz auf dem Bildschirm und sind gross genug für einen Finger."""
    enter("Klotzhafen"); shell("settings put system accelerometer_rotation 0")
    try:
        for r in (1, 0, 3):
            shell(f"settings put system user_rotation {r}"); time.sleep(4); w, h = size()
            if h > w: break
        assert h > w, f"Das Fenster lässt sich nicht hochkant stellen: {w} x {h}"
        def fits(*names):
            # Eine Kachel und die Schrift darin heissen gleich; getippt wird auf die ganze Kachel.
            area = lambda q: (q[2] - q[0]) * (q[3] - q[1]); nodes = screen(); seen = named(nodes); d = density(); ours = box(seen["Hafen"]); print("Fenster", ours, "Bildschirm", size())
            for n in names:
                q = max((box(v) for v in nodes if (v.get("content-desc") or v.get("text") or "").startswith(n)), key=area, default=None); assert q, f"„{n}“ fehlt, zu sehen sind {sorted(seen)}"
                assert q[0] >= ours[0] and q[1] >= ours[1] and q[2] <= ours[2] and q[3] <= ours[3] and min(q[2] - q[0], q[3] - q[1]) >= 47 * d, f"„{n}“ liegt nicht ganz im Fenster oder ist zu klein: {q}"
        tap("Idee"); see("Wunsch weglegen"); picture("Klotzhafen", "14-hochkant-wunsch"); fits("Wunsch: ", "Wunsch weglegen", "Pause", "Idee", "Kiro läuft"); tap("Pause"); wait(25); picture("Klotzhafen", "15-hochkant-menue"); fits("Weiterbauen", "Fertig für heute", "Wellen ", "Neu anfangen"); tap("Weiterbauen")
    finally: shell("settings put system user_rotation 0; settings put system accelerometer_rotation 1"); time.sleep(3)
def calm():
    """Wer in Android die Animationen ausschaltet, sieht ruhigere Bilder, aber alles kommt an."""
    shell("settings put global animator_duration_scale 0"); to_cards()
    try:
        if "Inselretter" in PART:
            first_mission(); drive("Ohne Animationen angekommen"); picture("Inselretter", "16-ruhig"); leave("Inselretter")
        if "Heldenkino" in PART: enter("Heldenkino"); tap_node(a_film()); whole_film("Ohne Animationen bis zum Plakat"); picture("Heldenkino", "16-ruhig"); leave("Heldenkino")
    finally: shell("settings put global animator_duration_scale 1")
def split(title, page, names, name):
    """Geteilter Bildschirm: Die Knöpfe passen auch in ein halbes Fenster. Der Klotzhafen ist genau hier einmal abgestürzt, und danach lag der Startbildschirm da, als hätte nur das Teilen nicht geklappt. Darum kommt nach jedem Versuch zuerst die Frage nach einem Absturz. Einen zweiten gibt es nur, wenn die App lebt und der Emulator nicht geteilt hat; klappt auch der nicht, ist nichts bewiesen und der Schritt gescheitert."""
    for last in (False, True):
        page(); w, h = size(); me = pid(); m = re.search(r"\* Task\{[^\n]*#(\d+)[^\n]*app\.meinplayer", shell("dumpsys activity activities")); assert m, "Die Nummer der Aufgabe ist nicht zu finden"
        try:
            print("Teilen:", shell(f"dumpsys activity service SystemUIService WMShell splitscreen moveToSideStage {m[1]} 1")[-300:]); time.sleep(4); healthy(me)
            frame = re.search(r"mBounds=Rect\((\d+), (\d+) - (\d+), (\d+)\)", shell(f"dumpsys activity activities | grep -A12 {activity(title)} | grep -m1 mBounds")); wide = int(frame[3]) - int(frame[1]) if frame else w; half = front(title) and wide <= w * .8
            if half or last: picture(title, name)
            if half: seen = sight(); gone = [n for n in names if not any(k.startswith(n) for k in seen)]; healthy(me); assert not gone, f"Im halben Fenster fehlen {gone}"; print(f"ok   {title}: geteilt, {wide} von {w} Punkten breit", flush=True)
            else: print(f"Nicht geteilt ({wide} von {w} Punkten), vorn ist", *resumed(), flush=True)
        finally: shell(f"dumpsys activity service SystemUIService WMShell splitscreen removeFromSideStage {m[1]}"); time.sleep(2); shell("input keyevent 3"); time.sleep(2)
        # Auch das Zurück auf die ganze Breite darf nichts umwerfen.
        healthy(me); to_cards()
        if half: return
    raise AssertionError(f"{title}: Der Bildschirm liess sich auch beim zweiten Mal nicht teilen ({wide} von {w} Punkten). Abgestürzt ist nichts, aber geteilt war das Spiel nie zu sehen")

def harbour_split(): enter("Klotzhafen"); tap("Pause"); wait(25)
def comic_split(): enter("Heldenkino"); foyer() if find("Ins Foyer") else None; tap("Meine Filme"); see("Neuer Film"); wait(20); tap("Neuer Film"); see("Film ab"); wait(20)
def offline():
    """Eine halbe Minute ohne Netz: Spielen braucht keines."""
    enter("Klotzhafen"); me = pid(); flight(True)
    try: brick("s", 4); time.sleep(30); brick("s", 4)
    finally: flight(False)
    brick("s", 4); healthy(me); leave("Klotzhafen")
def two_cards():
    """Zwei Karten zugleich: kein Absturz, und danach ist die Seite „Spielen“ wieder zu erreichen."""
    # Nach dem Inselretter steht die Seite unten, die beiden Karten liegen ganz oben.
    for _ in range(4): shell("input swipe 400 500 400 1200 300"); time.sleep(1)
    until("Zwei Karten sind zu sehen", lambda: {"Klotzhafen", "Heldenkino"} <= named().keys() or shell("input swipe 400 900 400 500 400") is None); seen = named(); spot = lambda n: "{} {}".format((n[0] + n[2]) // 2, (n[1] + n[3]) // 2)
    shell(f"input tap {spot(box(seen['Klotzhafen']))} & input tap {spot(box(seen['Heldenkino']))} & wait"); time.sleep(6); healthy(); both = [t for t in ("Klotzhafen", "Heldenkino") if pages(t)]; print("Offen:", both)
    # Zwei Tipps aus zwei Befehlen sind für Android ein einziger springender Finger. Dreht sich dabei gerade der Bildschirm, hält das System das manchmal für den Wisch zum Startbildschirm und bleibt halb darin hängen:
    # Das Spiel ist zu sehen, aber die Tasten bekommt der Startbildschirm. Echte Finger können das nicht. Zu Ende geführt, geht es danach vom App-Symbol aus weiter.
    if any("auncher" in l for l in resumed()):
        print("Der Startbildschirm hängt halb darüber: einmal Home, dann das App-Symbol", flush=True); shell("input keyevent 3"); time.sleep(3); open_app(); time.sleep(4); until("Wieder bei der App", lambda: not any("auncher" in l for l in resumed()) and (outside() or any(front(t) for t in both))); healthy()
    for _ in range(2):
        t = next((t for t in both if front(t)), None)
        if t: leave(t) if len(both) == 1 else shell("input keyevent 4")
    if not outside(): to_cards()
    healthy()

# --- Der Lauf ---

def begin():
    put_on(APK)
    if PLACE_NAME == "tablet":
        # Masse wie beim Tablet im Kinderzimmer, siehe klotzhafen.py
        shell("wm size 800x1280"); shell("wm density 213"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); time.sleep(3)
    prepare(); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()
    # Erst nach dem ersten Spiel steht etwas von der Spielzeit in der Datei. Und in den Spielen bewegt sich wieder alles.
    shell("settings put global animator_duration_scale 1"); enter(PART[0], False); wait(120); shell("input keyevent 3"); stored("Die Spielzeit ist gemerkt", lambda: '"kids":{"' in inside(f"cat {HOME}/zeit.json"), 40); unlimited(); to_cards()
def whole(title, script):
    """Ein Spiel von vorn bis hinten. Jeder Teil ist ein eigener Schritt; nach einem Fehler beginnt der nächste mit einer frisch geöffneten App."""
    again = lambda: (to_cards(), enter(title)); parts = []
    if not step(f"{title}: öffnen", lambda: parts.extend(script()), to_cards): step(f"{title}: noch einmal öffnen", lambda: parts.extend(script()), to_cards)
    for what, act in parts: step(f"{title}: {what}", lambda: (act(), healthy()), again)
    step(f"{title}: Speicher", lambda: weigh(f"{title} nach dem Spielen")); step(f"{title}: Home, letzte Apps, Bildschirm aus", lambda: pause_and_return(title), again)
    if title in ("Inselretter", "Heldenkino"): step(f"{title}: abgeschossen", lambda: killed(title), again)
    step(f"{title}: hinaus", lambda: (leave(title), checked(title), discreet(title)), to_cards); step(f"{title}: zwei schnelle Tipps auf die Karte", lambda: quick_taps(title), to_cards)
def wilder(title, salt=0):
    enter(title); weigh(f"{title} offen"); time.sleep(20); wild(title, MINUTES, lambda: enter(title), salt); weigh(f"{title} nach dem wilden Spielen"); picture(title, "30-wild"); checked(title); killed(title); leave(title)

EVENINGS = {"Heldenkino": evening_film, "Inselretter": evening_drive, "Würfelwelt": lambda: (enter("Würfelwelt"), evening("Würfelwelt", "Mumpel, überspringen", ("Drehen",), lambda: tap("Drehen")))}
if __name__ == "__main__":
    if not step("Anmelden, Kinderprofil, unbegrenzte Spielzeit", begin): finish()
    if EVENING:
        # Der Abend hat seinen eigenen Lauf: So fällt er nicht als Erster weg, und kein wildes Tippen hat vorher den Film weggelegt.
        for t in PART: step(f"Ein Abend: {t}", EVENINGS[t], need=18)
        step("Zum Schluss", healthy, need=1); finish()
    scripts = {"Klotzhafen": klotzhafen, "Inselretter": inselretter, "Heldenkino": heldenkino, "Würfelwelt": wuerfelwelt}
    for t in PART: whole(t, scripts[t])
    if PLACE_NAME == "handy" and "Klotzhafen" in PART: step("Zwei Karten zugleich", two_cards, to_cards); step("Eine halbe Minute ohne Netz", offline, lambda: (flight(False), to_cards()))
    if PLACE_NAME == "fold":
        for t, act in (("Klotzhafen", fold_harbour), ("Inselretter", fold_isles), ("Heldenkino", fold_cinema), ("Würfelwelt", fold_cubes)):
            if t in PART: step(f"{t}: auf- und zuklappen", act, lambda: (swing(180, 180), to_cards()), 10 if t == "Heldenkino" else 6); step(f"{t}: nach dem Klappen hinaus", lambda: leave(t), to_cards)
        if "Klotzhafen" in PART: step("Klotzhafen: aufgeklappt und hochkant", upright, to_cards); step("Klotzhafen: danach hinaus", lambda: leave("Klotzhafen"), to_cards)
    if PLACE_NAME == "tablet":
        step("Ohne Animationen", calm, to_cards)
        if "Heldenkino" in PART: step("Geteilt: der Comic", lambda: split("Heldenkino", comic_split, ("Film ab", "Was passiert?", "Ins Foyer"), "17-geteilt"), to_cards)
        if "Klotzhafen" in PART: step("Geteilt: das Menü im Klotzhafen", lambda: split("Klotzhafen", harbour_split, ("Weiterbauen", "Fertig für heute", "Neu anfangen"), "17-geteilt"), to_cards)
    for t in PART: step(f"{t}: wildes Tippen", lambda: wilder(t), to_cards, MINUTES + 6)
    if BY_HAND:
        for t in PART: step(f"{t}: fünfmal auf und zu", lambda: round_trips(t), to_cards)
    step("Zum Schluss", healthy, need=1); finish()
