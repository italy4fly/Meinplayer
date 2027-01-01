"""Klotzhafen, Inselretter, Heldenkino und Würfelwelt am Fernseher, ganz durchgespielt und nur mit den Tasten der Fernbedienung; dazu das Kinderradio und ein Abend. Aufruf wie test.py"""
from tasten import *
from wild import *

RAIL = ("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen")
ORDER = ("Klotzhafen", "Heldenkino", "Inselretter", "Würfelwelt")
PART = [t for t in ORDER if GAMES[t] in (os.environ.get("SPIELE_TEIL") or "klotzhafen,inselretter,heldenkino,wuerfelwelt").split(",")]
def picture(title, name): shot(f"{GAMES[title]}-{name}")
def pin(digits):
    for d in digits: shell(f"input keyevent {7 + int(d)}"); time.sleep(.4)
def on_rail(who): until("in der Leiste", lambda: any((focus() or "?").startswith(r) for r in RAIL + who) or press("links"))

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
    shell(f"am force-stop {PKG}"); start_tv(); until("Wieder da", lambda: find("Wer schaut?") or find("Start"), 60); time.sleep(2)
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
    time.sleep(1); was = checked(title); to_cards(title); enter(title, False); assert save(title) == was, f"Der Spielstand hat sich geändert:\n{was[:600]}\n--- jetzt\n{save(title)[:600]}"; press("ok"); wait(40); assert front(title)
def round_trips(title):
    used = []
    for _ in range(5): enter(title); leave(title); used.append(memory())
    print(f"SPEICHER {title} nach jedem Schliessen: {used} MB, vom 2. zum 5. {used[4] - used[1]:+d} MB", flush=True); assert max(used) < 900, f"{max(used)} MB sind zu viel"; healthy()

# --- Klotzhafen ---

def town():
    rows = [l for l in save("Klotzhafen").split("\n")[1:] if not l.startswith("weg:")]; return [(f[1], int(f[2]), int(f[3])) for f in (p.split(",") for p in (rows or [""])[-1].strip().split(";")) if len(f) == 4]
def klotzhafen():
    T = "Klotzhafen"
    def roof():
        # Im Regal: Farbe, Baustein, langer Stein, Fenster, Dach …, zuletzt der Haken. Beim ersten Mal steht der Rahmen auf dem Baustein.
        press("ok"); stored("Ein Baustein steht", lambda: [p[0] for p in town()] == ["s"]); press("runter", "rechts", "rechts", "rechts", "hoch", "ok"); stored("Ein Dach sitzt darauf", lambda: [p[0] for p in town()] == ["s", "r"]); picture(T, "03-dach")
        press("runter", *["links"] * 4); picture(T, "04-topf"); press("hoch", "rechts", "rechts"); wait(20); picture(T, "05-farben"); press("ok", "rechts", "ok"); stored("Nach dem Farbwechsel ist es noch ein Dach, und zwar ein grünes", lambda: len(town()) == 3 and town()[-1][:2] == ("r", 2))
    def hook():
        was = town(); press("runter", *["rechts"] * 11, "hoch"); wait(20); picture(T, "06-haken"); press("ok"); stored("Ein Stein ist weggenommen", lambda: len(town()) == len(was) - 1); press("runter", *["links"] * 10, "hoch")
    def wish():
        # Oben steht der Rahmen zuerst auf Kiro, links davon liegt die Idee.
        press("hoch", "links", "ok"); until("Ein Wunsch steht da", lambda: find("Wunsch weglegen")); wait(30); picture(T, "07-wunsch"); n = told(); press("links", "links", "links", "ok"); stored("Der Wunsch ist zu hören", lambda: told() > n); press("rechts", "ok"); until("Der Wunsch ist weggelegt", lambda: not find("Wunsch", False)); press("runter")
    enter(T, False); picture(T, "01-start"); press("ok"); wait(40); picture(T, "02-leer"); return [("Dach, Farbe, wieder ein Dach", roof), ("Der Greifhaken", hook), ("Wunschkarte und Kreuz", wish)]

# --- Inselretter ---

def inselretter():
    T = "Inselretter"
    def first():
        see("Tamo", "Fertig gewählt"); picture(T, "02-helfer"); first_ = re.search(r"^fahrt:0\|(\w+)", save(T), re.M); who = dict(OTTER="Tamo", BADGER="Runa", IBEX="Jorin", OWL="Nelja")[first_[1] if first_ else "OTTER"]
        walk(places(screen()), who, "Fertig gewählt"); see("Losfahren"); wait(30); spots = places(screen()); picture(T, "03-plan"); n = told(); walk(spots, walk(spots, "Nach rechts", "Hinweis"), "Nach rechts", False); stored("Der Hinweis spricht", lambda: told() > n)
        press("ok", "ok"); stored("Zwei Pfeile liegen auf dem Band", lambda: re.search(r"\|RIGHT:1 RIGHT:1\||\|RIGHT:2\|", line(T, "fahrt"))); walk(places(screen()), "Nach rechts", "Losfahren"); end = time.time() + 20
        # Wer mit OK losfährt und einfach weiterdrückt, will nicht anhalten.
        while time.time() < end and "0" not in line(T, "geholfen").split(","): shell("input keyevent 23"); time.sleep(.35)
        stored("Das erste Tier ist gerettet, obwohl OK immer weiter gedrückt wurde", lambda: "0" in line(T, "geholfen").split(","), 120); wait(60); picture(T, "04-freude")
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
def held(): return (lines("Heldenkino", "held") or [""])[-1].split(",")
def heldenkino():
    T = "Heldenkino"
    def hero():
        # Wie viele Bilder und Farben jeder Bereich hat, steht in Hero.kt.
        press(*way(workshop(0, SHAPES, 8), ("Bild", 0), "Die Haare"), "ok"); wait(25); walk(workshop(0, HAIRS, 8), ("Bild", 0), ("Bild", 3)); stored("Zwei Zöpfe", lambda: held()[4:5] == ["3"]); wait(60); picture(T, "02-werkstatt")
        press(*way(workshop(0, HAIRS, 8), ("Bild", 3), "Der Umhang"), "ok"); wait(25); walk(workshop(0, CAPES, 8), ("Bild", 0), ("Bild", 1)); stored("Ein langer Umhang", lambda: held()[9:10] == ["1"]); wait(60)
        press(*way(workshop(0, CAPES, 8), ("Bild", 1), "Das Zeichen"), "ok"); wait(25); walk(workshop(0, EMBLEMS), ("Bild", 0), "Mehr zeigen"); wait(25); walk(workshop(1, EMBLEMS), "Mehr zeigen", ("Bild", 11)); until("Der Maltisch ist da", lambda: find("Maltisch")); wait(30)
        press("ok", "runter", "ok", "links", "ok"); stored("Ein eigenes Zeichen", lambda: held()[11:12] == ["11"] and held()[12] not in ("", "0")); picture(T, "03-maltisch")
        # Angefangen wird in Reihe 4, Spalte 5; danach steht der Rahmen eine Reihe tiefer und eine Spalte weiter links.
        walk(paper(), ("Feld", 43), "Fertig"); see("Die Haare"); wait(30); walk(workshop(1, EMBLEMS, 0, True), ("Bild", 11), "Fertig"); see("Film machen"); wait(60); picture(T, "04-karte")
    def comic():
        press("ok"); see("Film ab"); wait(30); spots = table(0, 6, 2, True); start = ("Reiter", 1)
        for panel, deed in ((1, 0), (2, 1)):
            walk(spots, start, ("Seite", panel)); wait(20); walk(spots, ("Seite", panel), ("Reiter", 3)); wait(20); walk(spots, ("Bild", 0), ("Bild", deed)); stored(f"Bild {panel + 1} erzählt etwas", lambda: (line(T, "film").split("|") + ["", "", ""])[2].split("/")[panel].split(".")[5] == str(deed)); start = ("Bild", deed)
        picture(T, "05-comic"); walk(spots, start, "Film ab"); until("Der Film läuft", lambda: not find("Film ab")); wait(320); picture(T, "06-film"); wait(500); picture(T, "07-film")
        until("Das Plakat hängt", lambda: find("Film anschauen"), 420); stored("Der Film ist gezeigt", lambda: line(T, "film").split("|")[1] == "1"); wait(30); picture(T, "08-plakat")
    enter(T, False); picture(T, "01-start"); press("ok"); wait(60); return [("Ein Held mit eigenem Zeichen", hero), ("Comic und ganzer Film", comic)]
SHAPES, HAIRS, CAPES, EMBLEMS = 6, 12, 6, 12

# --- Würfelwelt ---

def done(): return [d for d in line("Würfelwelt", "fertig").split(",") if d]
def view(): return line("Würfelwelt", "blick").split(",")[0]
def wuerfelwelt():
    T = "Würfelwelt"
    def tower():
        # Vom Würfel ins Regal, von dort hinauf zu „Drehen“, und weiter nach den Plätzen auf dem Bildschirm. Das Regal selbst ist auf diesem Weg nicht dabei.
        press("zurueck", "hoch"); walk({k: v for k, v in places(screen()).items() if k in ("Pause", "Rückgängig", "Drehen", "Näher", "Ganze Insel", "Baupläne", "Werkstatt")}, "Drehen", "Baupläne"); see("Bauplan Kleiner Turm"); wait(30); picture(T, "03-plaene"); press("ok")
        stored("Der Plan ist offen", lambda: line(T, "seite").endswith(",plan")); wait(220); picture(T, "04-plan"); press("ok"); wait(40)
        for _ in range(24):
            if "turm" in done(): break
            if find("Mumpel, überspringen"): press("zurueck"); wait(25); continue
            was = lines(T, "lage"); press("ok"); wait(30)
            # Kommt nichts dazu, liegt das falsche Material in der Hand: im Regal eines weiter.
            if lines(T, "lage") == was and "turm" not in done(): press("zurueck", "rechts", "ok"); wait(20)
        stored("Der kleine Turm ist fertig", lambda: "turm" in done()); wait(60); picture(T, "05-turm")
    def turn():
        was = view(); before = lines(T, "lage"); press("zurueck", "hoch")
        # Drehen und sofort weiterbauen: Gebaut wird erst, wenn das neue Bild da ist, und dann dort, wo der Rahmen steht.
        shell("input keyevent 23; input keyevent 4; input keyevent 23; input keyevent 23; input keyevent 23"); stored("Gedreht", lambda: view() != was); wait(200); press("ok"); stored("Und gebaut", lambda: lines(T, "lage") != before); picture(T, "06-gedreht"); healthy()
    enter(T, False); picture(T, "01-start"); press("ok"); wait(60); picture(T, "02-insel"); return [("Der kleine Turm", tower), ("Drehen und gleich bauen", turn)]

# --- Radio und Abend ---

def radio():
    """Die Sender stehen über den Karten. Jedes OK auf der Wolke hört man."""
    cards(); press("hoch"); until("In der Zeile mit dem Radio", lambda: "Radio an" in focus() or press("hoch")); move("rechts", "Wolkenradio"); picture("Klotzhafen", "40-radio")
    def heard(secs):
        end = time.time() + secs
        while time.time() < end and not sounding(): time.sleep(1)
        return sounding()
    press("ok"); first = heard(40)
    try:
        if not first: note("Kinderradio: Der Sender ist von diesem Rechner aus nicht zu hören"); return
        print("ok   Das Wolkenradio spielt", flush=True); press("ok"); hush("Wolkenradio, zweites OK", 3); press("ok"); assert heard(40), "Nach dem dritten OK bleibt das Wolkenradio still"
    finally:
        # Liefe es weiter, wäre danach kein Spiel mehr still.
        move("links", "Radio a"); press(*["ok"] if "Radio aus" in focus() else [])
    hush("Das Radio ist aus")
def evening():
    """Ein Abend im Klotzhafen: Noch drei Minuten und fünf Sekunden."""
    T = "Klotzhafen"; nearly_over(); to_cards(T); enter(T); said = False; end = time.time() + 14 * 60; last = 0
    while not find("Tschüss"):
        assert time.time() < end, f"Nach 14 Minuten ist es noch nicht Nacht. Satz gesehen: {said}"
        if not said and find(SOON[T], False): said = True; print("ok   Der Satz vom Feierabend steht da", flush=True); picture(T, "20-feierabend")
        if time.time() - last > 25: last = time.time(); press("rechts" if int(last) % 2 else "links")
        time.sleep(2)
    assert said, "Es wurde Nacht, ohne dass der Satz vom Feierabend zu sehen war"; assert "Weiterbauen" not in named(), "Nach Feierabend lässt sich noch weiterbauen"; wait(200); picture(T, "22-nacht"); press("ok"); until("Zurück bei den Spielen", outside); until("Die Karte schläft", lambda: find(ASLEEP[T], False)); picture(T, "23-karte-schlaeft"); unlimited(); to_cards(); healthy()

# --- Der Lauf ---

def begin():
    inside("id"); print(adb("install", "-r", APK))
    shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 1"); adb("logcat", "-G", "8M"); adb("logcat", "-c")
    start_tv(); sign_in_by_phone(); until("Angemeldet", lambda: find("Jetzt im Fernsehen"), 60); time.sleep(1)
    # Ein Kinderprofil, Taste für Taste wie in test_tv_spiele.py
    on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Hinzufügen"); press("ok"); focus_on("OK zum Eintippen"); press("ok"); until("Tastatur", lambda: find("Leerzeichen")); shell("input text mia"); move("runter", "Fertig"); press("ok")
    until("Name steht da", lambda: "Name ändern" in focus()); move("runter", "Nur, was du freigibst"); press("ok"); move("runter", "Weiter"); press("ok"); until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
    focus_on("Freigeben"); press("ok"); until("Freigegeben", lambda: not find("Freigeben")); until("Zurück am Start", lambda: find("Jetzt im Fernsehen") or press("zurueck")); time.sleep(1)
    on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Mia"); press("ok"); until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)
    cards(PART[0]); enter(PART[0], False); wait(120); shell("input keyevent 3"); stored("Die Spielzeit ist gemerkt", lambda: '"kids":{"' in inside(f"cat {HOME}/zeit.json"), 40); unlimited(); to_cards(PART[0])
def whole(title, script):
    again = lambda: (to_cards(title), enter(title)); parts = []
    if not step(f"{title}: öffnen", lambda: parts.extend(script()), to_cards): step(f"{title}: noch einmal öffnen", lambda: parts.extend(script()), to_cards)
    for what, act in parts: step(f"{title}: {what}", lambda: (act(), healthy()), again)
    step(f"{title}: Speicher", lambda: weigh(f"{title} nach dem Spielen")); step(f"{title}: Fernseher aus und an", lambda: sleep_and_wake(title), again)
    if title in ("Inselretter", "Heldenkino"): step(f"{title}: abgeschossen", lambda: killed(title), again)
    step(f"{title}: hinaus", lambda: (leave(title), checked(title), discreet(title)), to_cards)
def wilder(title):
    enter(title); weigh(f"{title} offen"); time.sleep(20); wild(title, MINUTES, lambda: enter(title)); weigh(f"{title} nach dem wilden Spielen"); picture(title, "30-wild"); checked(title); killed(title); leave(title)

if __name__ == "__main__":
    if not step("Anmelden, Kinderprofil, unbegrenzte Spielzeit", begin): finish()
    scripts = {"Klotzhafen": klotzhafen, "Inselretter": inselretter, "Heldenkino": heldenkino, "Würfelwelt": wuerfelwelt}
    for t in PART: whole(t, scripts[t])
    step("Das Kinderradio", radio, to_cards)
    for t in PART: step(f"{t}: wildes Tippen", lambda: wilder(t), to_cards)
    for t in PART: step(f"{t}: fünfmal auf und zu", lambda: round_trips(t), to_cards)
    if "Klotzhafen" in PART: step("Ein Abend im Klotzhafen", evening, lambda: (unlimited(), to_cards()))
    step("Zum Schluss", healthy); finish()
