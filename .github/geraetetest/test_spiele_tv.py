"""Klotzhafen, Inselretter, Heldenkino und Würfelwelt am Fernseher, ganz durchgespielt und nur mit den Tasten der Fernbedienung; dazu das Kinderradio und ein Abend. Aufruf wie test.py
Der Emulator des Fernsehers lässt niemanden an die Dateien der App, auch nicht mit „adb root“. Darum zählt hier, was zu sehen und zu hören ist: die Namen der Knöpfe, welche Kachel gewählt ist, Zahlen im Regal, die Sätze der Erzählerin und der Vergleich von Bildern."""
from tasten import *
from wild import *

RAIL = ("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen")
ORDER = ("Klotzhafen", "Heldenkino", "Inselretter", "Würfelwelt")
PART = [t for t in ORDER if GAMES[t] in (os.environ.get("SPIELE_TEIL") or "klotzhafen,inselretter,heldenkino,wuerfelwelt").split(",")]
def picture(title, name): shot(f"{GAMES[title]}-{name}")
def small(title, name): return subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{GAMES[title]}-{name}.png", "-vf", "scale=160:90,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
def change(title, a, b):
    """Anteil der Fläche zwischen Knöpfen und Regal, der sich deutlich unterscheidet, wie in klotzhafen.py."""
    x, y = small(title, a)[160 * 25:160 * 65], small(title, b)[160 * 25:160 * 65]; assert x and y, f"Die Bilder {a} und {b} lassen sich nicht vergleichen"
    k = sum(abs(p - q) > 24 for p, q in zip(x, y)) / len(x); print(f"Unterschied {title} {a} und {b}: {k:.3f}", flush=True); return k
def picked(name):
    """Ist diese Kachel gewählt? Das meldet Android auch ohne Fokus."""
    nodes = screen(); n = next((n for n in nodes if n.get("content-desc") == name), None); return n is not None and chosen(nodes, n)
def pick(name): until(f"„{name}“ ist gewählt", lambda: picked(name))
def pin(digits):
    for d in digits: shell(f"input keyevent {7 + int(d)}"); time.sleep(.4)
def on_rail(who):
    """Nach links bis in die Leiste. Ein Blick je Taste: Er dauert auf dem Emulator bis zu zwei Sekunden."""
    until("in der Leiste", lambda: (focus() or "?").startswith(RAIL + who) or press("links"), 90)
def seek(key, text):
    """Wie move(), für lange Listen: Jeder Blick dauert auf dem Emulator ein bis zwei Sekunden."""
    until(f"mit {key} bis zu „{text}“", lambda: text in focus() or press(key), 150)

# --- Wohin führt eine Taste? Der Rahmen der Spiele ist kein Fokus von Android, darum rechnet der Test mit: dieselbe Regel wie next() in Frame.kt. ---

def follow(spots, at, key):
    """[spots] sind Namen mit Plätzen. Gibt es in der Richtung keinen, bleibt der Rahmen stehen."""
    x, y = spots[at]; best, least = at, 1e9
    for k, (sx, sy) in spots.items():
        dx, dy = sx - x, sy - y; along = dict(links=-dx, rechts=dx, hoch=-dy, runter=dy)[key]; aside = abs(dy if key in ("links", "rechts") else dx)
        if along <= .01: continue
        far = along + aside * (3 if key in ("links", "rechts") else 1.2)
        if far < least: least, best = far, k
    return best
def way(spots, at, to):
    """Die kürzeste Folge von Tasten von [at] nach [to]."""
    seen, todo = {at: []}, [at]
    while todo:
        k = todo.pop(0)
        if k == to: return seen[k]
        for key in ("links", "rechts", "hoch", "runter"):
            n = follow(spots, k, key)
            if n not in seen: seen[n] = seen[k] + [key]; todo.append(n)
    raise AssertionError(f"Von „{at}“ führt keine Taste zu „{to}“. Plätze: {spots}")
def walk(spots, at, to, ok=True):
    press(*way(spots, at, to)); press(*["ok"] if ok else []); return to
def places(nodes, but=()):
    """Die Plätze, wie sie auf dem Bildschirm stehen; was den ganzen Bildschirm füllt, ist kein Knopf."""
    w, h = 1920, 1080; out = {}
    for n in nodes:
        name = n.get("content-desc"); q = box(n)
        if name and name not in but and not name.startswith("Radio") and (q[2] - q[0]) * (q[3] - q[1]) < w * h * .6: out[name] = ((q[0] + q[2]) / 320, (q[1] + q[3]) / 320)
    return out

# --- Hinein und hinaus ---

def cards(title="Klotzhafen"):
    on_rail(("Mia",)); move("runter", "Spielen"); press("ok"); focus_on("Klotzhafen")
    if title != "Klotzhafen": move("rechts", title)
def to_cards(title="Klotzhafen"):
    """Die App beginnt neu, und Mia steht vor ihren Karten."""
    shell(f"am force-stop {PKG}"); start_tv(); missing = 0
    def there():
        """Der Startbildschirm des Fernsehers legt sich manchmal mit eigener Werbung über die eben gestartete App. Dann noch einmal hervorholen."""
        nonlocal missing
        if find("Wer schaut?") or find("Start"): return True
        missing = 0 if outside() else missing + 1
        if missing >= 5: print("Die App liegt nicht vorn:", *resumed(), flush=True); start_tv(); missing = 0
    until("Wieder da", there, 90); time.sleep(2)
    if find("Wer schaut?"): until("Mia gewählt", lambda: "Mia" in focus() or press("rechts")); press("ok"); until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)
    assert not find("Einstellungen"), "Nach dem Neustart steht das Kind im Profil der Eltern"; cards(title)
def enter(title, start=True):
    """Öffnet das Spiel. Der Fokus steht auf seiner Karte oder einer daneben."""
    if not outside(): to_cards(title)
    elif title not in focus():
        try: cards(title)
        except SystemExit: to_cards(title)
    press("ok"); until(f"{title} ist offen", lambda: front(title) and (find("Los") or find("Tschüss"))); wait(40)
    if start: press("ok"); wait(40)
def leave(title):
    """Hinaus mit der Zurück-Taste. Im Menü steht der Rahmen auf dem ersten Knopf; der zum Aufhören wird ausgerechnet."""
    backs = 0
    for _ in range(12):
        if outside(): break
        nodes = screen(); seen = named(nodes); end = "Fertig für heute" if "Fertig für heute" in seen else "Fertig" if "Meine Inseln" in seen and "Fertig" in seen else None
        if "Tschüss" in seen:
            # In der Nacht steht der Rahmen schon auf „Tschüss“. Ein zweites OK öffnete die Karte dahinter.
            wait(120); press("ok"); until("Zurück bei den Spielen", outside); break
        if end: at = "Weiterbauen" if "Weiterbauen" in seen else "Weiter"; names = {k: v for k, v in places(nodes).items() if k in ("Weiterbauen", "Weiter", "Fertig für heute", "Wellen an", "Wellen aus", "Neu anfangen", "Alte Stadt", "Fertig", "Meine Inseln", "Nacht", "Tag", "Ton aus", "Ton an")}; walk(names, at, end); wait(30)
        else: backs += 1; assert backs <= 6, f"Nach sechsmal Zurück noch in {title}"; press("zurueck"); wait(30)
    until("Zurück bei den Spielen", outside); hush(f"{title} verlassen"); assert pages(title) == 0, f"Von {title} ist noch eine Seite offen"; focus_on(title); print(f"ok   {title}: mit {backs}-mal Zurück hinaus", flush=True)
def sleep_and_wake(title):
    before = {n for n in named() if not n.startswith("Radio")}; me = pid(); shell("input keyevent 223"); hush(f"{title}: Fernseher aus"); shell("input keyevent 224"); time.sleep(2); shell("wm dismiss-keyguard")
    until(f"{title}: dieselbe Seite nach dem Einschalten", lambda: front(title) and before <= named().keys()); healthy(me)
def killed(title):
    """Die App verschwindet ohne Vorwarnung. Danach ist noch da, was vorher da war: im Hafen die Stadt, beim Inselretter der nächste Einsatz, im Heldenkino der Film, in der Würfelwelt der Vorrat im Regal."""
    picture(title, "28-vorher"); before, had = set(named()), supply(); to_cards(title); enter(title); assert front(title); wait(60); picture(title, "29-nachher"); now = named()
    if title == "Klotzhafen": assert change(title, "28-vorher", "29-nachher") < change(title, "02-leer", "28-vorher") / 2, "Die Stadt ist nach dem Neustart nicht dieselbe"
    else:
        # Nach einem geschafften Einsatz geht es auf der Seekarte weiter, sonst auf derselben Seite.
        gone = {n for n in before if not n.startswith("Radio")} - now.keys(); assert not gone or title == "Inselretter" and any(n.startswith("Einsatz 2: ") for n in now), f"Nach dem Neustart fehlen {sorted(gone)}"
        assert supply() == had, f"Vorrat vorher {had}, jetzt {supply()}"
    print(f"ok   {title}: nach dem Neustart noch alles da", flush=True)
def round_trips(title):
    used = []
    for _ in range(5): enter(title); leave(title); used.append(memory())
    print(f"SPEICHER {title} nach jedem Schliessen: {used} MB, vom 2. zum 5. {used[4] - used[1]:+d} MB", flush=True); assert max(used) < 900, f"{max(used)} MB sind zu viel"; healthy()

# --- Klotzhafen ---

def klotzhafen():
    T = "Klotzhafen"
    def roof():
        # Im Regal: Farbe, Baustein, langer Stein, Fenster, Dach …, zuletzt der Haken. Beim ersten Mal steht der Rahmen auf dem Baustein.
        pick("Ein Baustein"); press("ok", "runter", "rechts", "rechts", "rechts", "hoch", "ok"); pick("Ein Dach"); wait(20); picture(T, "03-dach"); change(T, "02-leer", "03-dach")
        press("runter", *["links"] * 4); picture(T, "04-topf"); press("hoch", "rechts", "rechts"); see("Farbe Grün"); wait(20); picture(T, "05-farben"); press("ok", "rechts"); until("Nach dem Farbwechsel ist es noch ein Dach, und die Töpfe sind zu", lambda: picked("Ein Dach") and not find("Farbe Grün")); press("ok"); wait(20); picture(T, "05-gruenes-dach"); change(T, "03-dach", "05-gruenes-dach")
    def hook():
        # Der Rahmen kommt beim Dach ins Regal zurück. Der Haken liegt sieben Plätze weiter und ist der letzte; noch einmal rechts führte wieder zum Farbtopf.
        press("runter", *["rechts"] * 7, "hoch"); pick("Wegnehmen"); wait(20); picture(T, "06-haken"); press("ok"); wait(20); picture(T, "06-weggenommen"); change(T, "06-haken", "06-weggenommen"); press("runter", *["links"] * 10, "hoch"); pick("Ein Baustein")
    def wish():
        # Oben steht der Rahmen zuerst auf Kiro, links davon liegt die Idee.
        press("hoch", "links", "ok"); until("Ein Wunsch steht da", lambda: find("Wunsch weglegen")); wait(30); picture(T, "07-wunsch"); press("links", "links", "links"); audible("Der Wunsch", lambda: press("ok"), lambda: press("ok")); press("rechts", "ok"); until("Der Wunsch ist weggelegt", lambda: not find("Wunsch", False)); press("runter")
    def street():
        """Ein einzelner Stein geht im Bild unter, eine ganze Strasse nicht."""
        press(*["links"] * 13); [press("ok", "rechts") for _ in range(10)]; wait(60); picture(T, "08-strasse"); assert change(T, "02-leer", "08-strasse") > .02, "Es wurde nichts gebaut"
    enter(T, False); picture(T, "01-start"); press("ok"); wait(40); picture(T, "02-leer"); return [("Dach, Farbe, wieder ein Dach", roof), ("Der Greifhaken", hook), ("Wunschkarte und Kreuz", wish), ("Eine ganze Strasse", street)]

# --- Inselretter ---

def inselretter():
    T = "Inselretter"
    def first():
        see("Tamo", "Fertig gewählt"); picture(T, "02-helfer"); who = next((n for n in ("Tamo", "Runa", "Jorin", "Nelja") if picked(n)), None); assert who, "Kein Helfer ist gewählt"
        walk(places(screen()), who, "Fertig gewählt"); see("Losfahren"); wait(30); spots = places(screen()); picture(T, "03-plan"); walk(spots, "Nach rechts", "Hinweis", False); audible("Der Hinweis", lambda: press("ok"), lambda: press("ok")); walk(spots, "Hinweis", "Nach rechts", False)
        press("ok", "ok"); see("Kachel 1", "Kachel 2"); assert not find("Kachel 3"), "Auf dem Band liegt mehr als verlangt"; walk(places(screen()), "Nach rechts", "Losfahren"); end = time.time() + 20
        # Wer mit OK losfährt und einfach weiterdrückt, will nicht anhalten. Angekommen wird weitergedrückt, darum kann schon der nächste Einsatz offen sein.
        while time.time() < end and not find("Nochmals"): [shell("input keyevent 23") or time.sleep(.3) for _ in range(3)]
        until("Das erste Tier ist gerettet, obwohl OK immer weiter gedrückt wurde", lambda: find("Nochmals") or find("Einsatz 2: ", False) or find("Fertig gewählt"), 120); wait(60); picture(T, "04-freude")
    enter(T, False); picture(T, "01-start"); press("ok"); wait(60); return [("Der erste Einsatz nur mit Tasten", first)]

# --- Heldenkino: Die Plätze stehen in Play.spots(), nicht auf dem Bildschirm. ---

AREAS = ("Der Körper", "Die Haare", "Das Gesicht", "Der Anzug", "Der Umhang", "Die Maske", "Das Zeichen", "Der Tierfreund", "Die Heldenkraft", "Der Name")
def options(x, y, wide, first, n, cols, more): return {**{("Bild", first + i): (x + (i % cols + .5) * wide / cols, y + i // cols) for i in range(n)}, **({"Mehr zeigen": (x + wide + 1, y + (6 // cols - 1) / 2)} if more else {})}
def workshop(sheet, total, colors=0, brush=False):
    first = sheet * 6
    return {"Haus": (0, 0), "Ton": (0, 1), "Zurück": (2, 0), "Würfel": (2, 1), "Fertig": (2, 4), **{a: (4 + i % 5, i // 5) for i, a in enumerate(AREAS)}, **options(3.6, 2, 4.8, first, min(6, total - first), 3, total > 6), **{("Farbe", i): (4 + i * 4 / 7, 4) for i in range(colors)}, **({"Malen": (6, 4)} if brush else {})}
def paper(): return {**{("Feld", l * 10 + c): (c, l) for l in range(8) for c in range(10)}, "Zurück": (12, 0), "Leer": (12, 2.5), "Ton": (12, 5), "Fertig": (12, 7)}
def table(first, n, cols, more, panels=3):
    """Der Comic: links die Vorschau und die Bilder, rechts die Bereiche und was es dort gibt."""
    return {"Haus": (0, 0), "Ton": (1, 0), "Zurück": (2, 0), "Tauschen": (3, 0), "Film ab": (8, 0), "Vorschau": (1.5, 2), **{("Seite", i): (i, 4) for i in range(panels)}, "Neu": (3, 4), **{("Reiter", i): (5 + i % 4, 1 + i // 4) for i in range(7)}, "Würfel": (8, 2), **options(4.6, 3, 3.9, first, n, cols, more)}
def heldenkino():
    T = "Heldenkino"
    def hero():
        # Wie viele Bilder und Farben jeder Bereich hat, steht in Hero.kt.
        press(*way(workshop(0, SHAPES, 8), ("Bild", 0), "Die Haare"), "ok"); wait(25); walk(workshop(0, HAIRS, 8), ("Bild", 0), ("Bild", 3)); pick("Zwei Zöpfe"); wait(60); picture(T, "02-werkstatt")
        press(*way(workshop(0, HAIRS, 8), ("Bild", 3), "Der Umhang"), "ok"); wait(25); walk(workshop(0, CAPES, 8), ("Bild", 0), ("Bild", 1)); pick("Ein langer Umhang"); wait(60)
        press(*way(workshop(0, CAPES, 8), ("Bild", 1), "Das Zeichen"), "ok"); wait(25); walk(workshop(0, EMBLEMS), ("Bild", 0), "Mehr zeigen"); wait(25); walk(workshop(1, EMBLEMS), "Mehr zeigen", ("Bild", 11)); until("Der Maltisch ist da", lambda: find("Maltisch")); wait(30); picture(T, "03-leeres-blatt")
        press("ok", "runter", "ok", "links", "ok"); wait(20); picture(T, "03-maltisch"); assert change(T, "03-leeres-blatt", "03-maltisch") > .01, "Auf dem Maltisch ist nichts gemalt"
        # Angefangen wird in Reihe 4, Spalte 5; danach steht der Rahmen eine Reihe tiefer und eine Spalte weiter links.
        walk(paper(), ("Feld", 43), "Fertig"); see("Die Haare", "Zeichen malen"); pick("Dein eigenes Zeichen"); wait(30); walk(workshop(1, EMBLEMS, 0, True), ("Bild", 11), "Fertig"); see("Film machen"); wait(60); picture(T, "04-karte")
    def comic():
        press("ok"); see("Film ab"); wait(30); spots = table(0, 6, 2, True); start = ("Reiter", 1)
        for panel, deed, name in ((1, 0, "Hallo sagen"), (2, 1, "Etwas suchen und finden")):
            walk(spots, start, ("Seite", panel)); wait(20); walk(spots, ("Seite", panel), ("Reiter", 3)); wait(20); walk(spots, ("Bild", 0), ("Bild", deed)); until(f"Bild {panel + 1} erzählt etwas", lambda: picked(name) and picked(f"Bild {panel + 1}")); start = ("Bild", deed)
        picture(T, "05-comic"); walk(spots, start, "Film ab"); until("Der Film läuft", lambda: not find("Film ab")); wait(320); picture(T, "06-film"); wait(500); picture(T, "07-film")
        until("Das Plakat hängt", lambda: find("Film anschauen"), 420); wait(30); picture(T, "08-plakat")
    enter(T, False); picture(T, "01-start"); press("ok"); wait(60); return [("Ein Held mit eigenem Zeichen", hero), ("Comic und ganzer Film", comic)]
SHAPES, HAIRS, CAPES, EMBLEMS = 6, 12, 6, 12

# --- Würfelwelt ---

def supply():
    """Was im Regal der Würfelwelt liegt, samt der Zahl daneben; in den anderen Spielen nichts."""
    nodes = screen(); return {n["content-desc"]: int(m[0]) for n in nodes if "Würfel" in n.get("content-desc", "") and (m := re.search(r"\d+", label(nodes, n)))}
def wuerfelwelt():
    T = "Würfelwelt"
    def tower():
        # Vom Würfel ins Regal, von dort hinauf zu „Drehen“, und weiter nach den Plätzen auf dem Bildschirm. Das Regal selbst ist auf diesem Weg nicht dabei.
        press("zurueck", "hoch"); walk({k: v for k, v in places(screen()).items() if k in ("Pause", "Rückgängig", "Drehen", "Näher", "Ganze Insel", "Baupläne", "Werkstatt")}, "Drehen", "Baupläne"); see("Bauplan Kleiner Turm"); wait(30); picture(T, "03-plaene"); press("ok")
        see("Plan verlassen"); wait(220); picture(T, "04-plan"); press("ok"); wait(40)
        for i in range(24):
            seen = named()
            if "Baupläne" in seen: break
            if "Mumpel, überspringen" in seen: press("zurueck"); wait(25); continue
            # Geht es lange nicht weiter, liegt das falsche Material in der Hand: im Regal eines weiter.
            press(*["zurueck", "rechts", "ok"] if i % 8 == 7 else ["ok"]); wait(30)
        until("Der kleine Turm ist fertig", lambda: find("Baupläne") and not find("Plan verlassen")); wait(60); picture(T, "05-turm")
    def turn():
        had = sum(supply().values()); assert had, "Im Regal stehen keine Zahlen"; press("zurueck", "hoch")
        # Drehen und sofort weiterbauen: Gebaut wird erst, wenn das neue Bild da ist, und dann dort, wo der Rahmen steht.
        shell("input keyevent 23; input keyevent 4; input keyevent 23; input keyevent 23; input keyevent 23"); wait(200); press("ok"); until("Gebaut: Im Regal liegt weniger", lambda: 0 < sum(supply().values()) < had); picture(T, "06-gedreht"); assert change(T, "05-turm", "06-gedreht") > .02, "Die Insel hat sich nicht gedreht"; healthy()
    enter(T, False); picture(T, "01-start"); press("ok"); wait(60); picture(T, "02-insel"); return [("Der kleine Turm", tower), ("Drehen und gleich bauen", turn)]

# --- Radio und Abend ---

def radio():
    """Die Sender stehen über den Karten. Jedes OK auf der Wolke hört man."""
    cards(); press("hoch"); until("In der Zeile mit dem Radio", lambda: "Radio an" in focus() or press("hoch")); move("rechts", "Wolkenradio"); picture("Klotzhafen", "40-radio")
    def heard(secs):
        end = time.time() + secs
        while time.time() < end and not (sounding() and tracks()): time.sleep(1)
        return sounding() and tracks()
    press("ok"); first = heard(40)
    try:
        if not first: note("Kinderradio: Der Sender ist von diesem Rechner aus nicht zu hören"); return
        print("ok   Das Wolkenradio spielt", flush=True); press("ok"); hush("Wolkenradio, zweites OK", 3); press("ok"); assert heard(40), "Nach dem dritten OK bleibt das Wolkenradio still"
    finally:
        # Liefe es weiter, wäre danach kein Spiel mehr still.
        move("links", "Radio a"); press(*["ok"] if "Radio aus" in focus() else [])
    hush("Das Radio ist aus")
def evening():
    """Ein Abend im Klotzhafen. „Heute noch 10 Minuten“ ist die kleinste Zeit, die Eltern hier einstellen können; gezählt wird in Schritten des Spiels, und die dauern auf einem langsamen Emulator länger als auf der Uhr."""
    T = "Klotzhafen"; enter(T); picture(T, "19-abend"); said = False; end = time.time() + 30 * 60; last = 0
    while not find("Tschüss"):
        assert time.time() < end, f"Nach 30 Minuten ist es noch nicht Nacht. Satz gesehen: {said}"
        if not said and find(SOON[T], False): said = True; print(f"ok   Der Satz vom Feierabend steht da, nach {(time.time() - end) / 60 + 30:.0f} Minuten", flush=True); picture(T, "20-feierabend")
        if time.time() - last > 25: last = time.time(); press("rechts" if int(last) % 2 else "links")
        time.sleep(2)
    assert said, "Es wurde Nacht, ohne dass der Satz vom Feierabend zu sehen war"; assert "Weiterbauen" not in named(), "Nach Feierabend lässt sich noch weiterbauen"; wait(200); picture(T, "22-nacht"); press("ok"); until("Zurück bei den Spielen", outside); until("Die Karte schläft", lambda: find(ASLEEP[T], False)); picture(T, "23-karte-schlaeft"); healthy()

# --- Der Lauf ---

def play_time():
    """In den Einstellungen der Eltern, mit dem Regler: unbegrenzt, für den Abend dazu noch zehn Minuten."""
    def asked():
        press("ok"); until("PIN oder gleich weiter", lambda: find("Eltern-PIN") or find("Jeden Tag: ", False))
        if find("Eltern-PIN"): pin("2580")
        focus_on("Jeden Tag: ")
    on_rail(("Ich",)); seek("runter", "Einstellungen"); press("ok"); focus_on("Inhalte aktualisieren"); seek("runter", "Spielzeit für Mia"); asked()
    for _ in range(4):
        # Von 20 bis 240 Minuten sind es 22 Stufen, die letzte heisst „Uneingeschränkt“.
        shell("input keyevent" + " 22" * 12); time.sleep(1.5)
        if "Jeden Tag: Uneingeschränkt" in focus(): break
    focus_on("Jeden Tag: Uneingeschränkt"); shot("spielzeit-regler"); press("ok"); until("Ohne Grenze", lambda: not find("Jeden Tag: ", False) and "Spielzeit für Mia" in (f := focus()) and "Uneingeschränkt" in f)
    if EVENING: asked(); move("hoch", "Heute noch 10 Minuten"); press("ok"); until("Noch zehn Minuten", lambda: find("Heute noch 10 Minuten, sonst uneingeschränkt"))
def begin():
    print(adb("install", "-r", APK))
    shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 1"); adb("logcat", "-G", "8M"); adb("logcat", "-c")
    start_tv(); sign_in_by_phone(); until("Angemeldet", lambda: find("Jetzt im Fernsehen"), 60); time.sleep(1)
    # Ein Kinderprofil, Taste für Taste wie in test_tv_spiele.py
    on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Hinzufügen"); press("ok"); focus_on("OK zum Eintippen"); press("ok"); until("Tastatur", lambda: find("Leerzeichen")); shell("input text mia"); move("runter", "Fertig"); press("ok")
    until("Name steht da", lambda: "Name ändern" in focus()); move("runter", "Nur, was du freigibst"); press("ok"); move("runter", "Weiter"); press("ok"); until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
    focus_on("Freigeben"); press("ok"); until("Freigegeben", lambda: not find("Freigeben")); until("Zurück am Start", lambda: find("Jetzt im Fernsehen") or press("zurueck")); time.sleep(1); play_time()
    on_rail(("Ich",)); seek("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Mia"); press("ok"); until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)
    cards(PART[0])
def whole(title, script):
    again = lambda: (to_cards(title), enter(title)); parts = []
    if not step(f"{title}: öffnen", lambda: parts.extend(script()), to_cards): step(f"{title}: noch einmal öffnen", lambda: parts.extend(script()), to_cards)
    for what, act in parts: step(f"{title}: {what}", lambda: (act(), healthy()), again)
    sound = lambda: (audible(f"{title} nach „Los“", lambda: enter(title)), leave(title))
    step(f"{title}: Speicher", lambda: weigh(f"{title} nach dem Spielen")); step(f"{title}: Fernseher aus und an", lambda: sleep_and_wake(title), again)
    step(f"{title}: abgeschossen", lambda: killed(title), again)
    step(f"{title}: hinaus", lambda: (leave(title), discreet(title)), to_cards); step(f"{title}: Ton beim Öffnen, Stille danach", sound, to_cards)
def wilder(title):
    enter(title); weigh(f"{title} offen"); time.sleep(20); wild(title, MINUTES, lambda: enter(title)); weigh(f"{title} nach dem wilden Spielen"); picture(title, "30-wild"); to_cards(title); enter(title); leave(title)

if __name__ == "__main__":
    if not step("Anmelden, Kinderprofil, Spielzeit", begin): finish()
    if EVENING: step("Ein Abend im Klotzhafen", evening, need=32); step("Zum Schluss", healthy, need=1); finish()
    note("Fernseher: Die Dateien der App sind hier nicht zu lesen. Ob ein Spielstand klein und unverändert ist, prüfen Handy, Fold und Tablet")
    scripts = {"Klotzhafen": klotzhafen, "Inselretter": inselretter, "Heldenkino": heldenkino, "Würfelwelt": wuerfelwelt}
    for t in PART: whole(t, scripts[t])
    step("Das Kinderradio", radio, to_cards)
    for t in PART: step(f"{t}: wildes Tippen", lambda: wilder(t), to_cards, MINUTES + 6)
    if BY_HAND:
        for t in PART: step(f"{t}: fünfmal auf und zu", lambda: round_trips(t), to_cards)
    step("Zum Schluss", healthy, need=1); finish()
