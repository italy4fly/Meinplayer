"""Die Sternenreise in der wirklichen Webansicht eines Geräts: öffnen, eine ganze Runde spielen, Sticker, ein Wort bauen, Eltern-PIN, neu starten, wildes Tippen; am Handy ein Abend, am Fold klappen. Aufruf wie test.py; SPIELE_ORT sagt, welches Gerät es ist (handy, fold, tablet)."""
from laden import *
from wild import *
import test_spiele as spiele

T = "Sternenreise"; PLACE_NAME = spiele.PLACE_NAME; to_cards = spiele.to_cards
EXERCISES = ("Buchstaben finden", "Womit fängt es an?", "Wörter lesen", "Wörter bauen", "Zählen", "Mehr oder weniger", "Plus", "Minus")
def picture(name): shot("sternenreise-" + name)
def unread():
    """Welche Übungen nicht zu lesen sind. Die Webansicht gibt ihren Inhalt nur nach und nach heraus, darum zählt immer ein ganzer Blick."""
    seen = texts(); return [e for e in EXERCISES if not any(e in t for t in seen)]
def journey(what):
    """Öffnet die Sternenreise, bis alle Übungen zu lesen sind. Auf Android 15 meldete die Webansicht einmal 40 Sekunden lang nur den Titel der Seite, obwohl das Bild alles zeigte: Genau dann, und nur einmal, wird sie neu geöffnet."""
    for attempt in range(2):
        scroll_to(T); tap(T); end = time.time() + 20
        # Erst muss die Seite vorn liegen. Ein Tipp, der verloren ging, wird einmal wiederholt.
        while not front(T) and time.time() < end: time.sleep(1)
        if not front(T):
            print("Die Seite ist nach 20 Sekunden nicht vorn:", *resumed(), sep="\n  ", flush=True); picture(f"zu-{attempt + 1}")
            if outside() and (n := find(T)): tap_node(n); until("Nach dem zweiten Tipp liegt sie vorn", lambda: front(T), 30)
        print("Vorn liegt:", *resumed()[:1], flush=True); end = time.time() + 60; gone = EXERCISES
        while time.time() < end:
            if front(T) and not (gone := unread()): print("ok  ", what, flush=True); return
            time.sleep(1)
        picture(f"ungelesen-{attempt + 1}"); print("Nicht zu lesen:", *gone, "Zu lesen ist:", *texts(), "Die Webansicht sagt:", adb("logcat", "-d", "-v", "time", "-s", "chromium", "cr_*")[-2500:], sep="\n", flush=True)
        # Den Titel mit dem Namen schreibt die Seite erst selbst: Steht er da, läuft sie, und es fehlt nur, was sie meldet.
        if attempt or not find("s Sternenreise", False): break
        to_cards()
    raise SystemExit("FEHLT: " + what)

def enter(title=T, start=True):
    if not outside(): to_cards()
    journey("Die Sternenreise ist offen"); time.sleep(1.5)
def leave(title=T):
    """Hinaus mit der Zurück-Taste und dem Knopf „Fertig“ auf der ersten Seite, höchstens sechsmal zurück."""
    for backs in range(8):
        if outside(): break
        assert backs <= 6, "Nach sechsmal Zurück noch in der Sternenreise"; n = find("Fertig")
        if n is not None: tap_node(n)
        else: shell("input keyevent 4")
        time.sleep(3)
    until("Zurück auf „Spielen“", lambda: outside() and find("Klotzhafen", False)); hush("Sternenreise verlassen"); assert pages(T) == 0, "Von der Sternenreise ist noch eine Seite offen"
# Die Prüfungen der anderen Spiele benutzen dieselben beiden Wege.
spiele.enter, spiele.leave = enter, leave

def reach(text, exact=True):
    """Auf einem niedrigen Bildschirm liegt manches unter dem Rand der Seite."""
    for _ in range(8):
        n = find(text, exact); w, h = size()
        if n is not None and (q := box(n))[3] - q[1] > 20 and q[1] >= 0 and q[3] <= h: return n
        shell(f"input swipe {w // 2} {h * 7 // 10} {w // 2} {h * 4 // 10} 500"); time.sleep(1)
    raise AssertionError(f"„{text}“ ist nicht zu erreichen, zu lesen ist: {texts()}")
def home():
    """Auf die erste Seite mit den Übungen. Eben erst aufgegangene Seiten nehmen noch keinen Tipp an."""
    for _ in range(4):
        if not unread(): return
        time.sleep(1.2); n = find("Zurück zur Übersicht"); tap_node(n) if n else shell("input keyevent 4"); time.sleep(2)
    until("Die Übungen stehen da", lambda: not unread(), 60)
def open_task(name):
    home(); tap_node(reach(name, False)); until("Die Erklärung", lambda: find("Los geht's")); time.sleep(1.2); tap("Los geht's"); until("Die Aufgabe steht da", lambda: find("Aufgabe nochmal anhören") and find("Zurück zur Übersicht")); time.sleep(1)
def progress(seen=None):
    """Wie weit die Runde ist, wie es die Punkte oben melden."""
    return next((int(m[1]) for t in (texts() if seen is None else seen) if (m := re.search(r"Fortschritt: (\d) von \d", t))), None)
def stars(): return json.loads(save(T).split("\n", 1)[1])

def tracks():
    """Tonspuren unserer App, wie sie gerade gemischt werden."""
    ours = pid().split(); return [l.strip()[:200] for l in shell("dumpsys media.audio_flinger").splitlines() if re.search(r"\byes\b", l) and any(re.search(rf"\b{p}\b", l) for p in ours)]
def voice():
    """Android führt ihren Abspieler immer als „idle“. Darum sagt es die App selbst; zum Nachlesen stehen die Tonspuren des Systems daneben."""
    open_task("Zählen"); picture("02-aufgabe"); before, heard_tracks = told(), []
    def heard():
        n = find("Aufgabe nochmal anhören"); tap_node(n) if n is not None else None
        for _ in range(8):
            heard_tracks.extend(tracks())
            if told() > before: return True
            time.sleep(.3)
    try: until("Die Erzählerin spricht", heard)
    finally: print("Tonspuren:", *heard_tracks[:4], "Abspieler:", *playbacks(), "Protokoll:", adb("logcat", "-d", "-s", "MeinPlayer")[-900:], sep="\n", flush=True)
    assert not told("Erzählerin stumm"), "Eine Aufnahme liess sich nicht abspielen"
def answers(nodes):
    """Zahlen zum Antippen; falsche sind nach dem Tipp ausgeschaltet."""
    return {t: n for n in nodes if n.get("clickable") == "true" and n.get("enabled") != "false" and (t := n.get("text") or n.get("content-desc") or "").isdigit()}
def whole_round():
    """Zählen von 0 bis 5: eine Antwort nach der anderen, bis die richtige dabei ist."""
    if progress() is None: open_task("Zählen")
    was = stars()["stars"] if save(T) else 0; tried, at, first = set(), None, set(); end = time.time() + 420
    while not find("Geschafft!"):
        assert time.time() < end, f"Nach sieben Minuten erst bei {at} von 5, probiert {sorted(tried)}, zu lesen {texts()}"; nodes = screen(); now = progress(texts(nodes)); all_ = answers(nodes)
        if now != at or set(all_) - first: at, tried, first = now, set(), set(all_); print("Aufgabe", at, "Antworten", sorted(all_), flush=True)
        left = [t for t in all_ if t not in tried]
        if left: tried.add(left[0]); tap_node(all_[left[0]])
        else: tried.clear()
        time.sleep(1.8)
    picture("03-geschafft"); see("Nochmal spielen", "Pause machen"); stored("Die Runde ist gezählt", lambda: stars()["stars"] == was + 5 and stars()["games"]["count"]["rounds"] >= 1); assert stars()["stickers"], "Es gab keinen Sticker"
def album():
    home(); n = len(stars()["stickers"]) if save(T) else 0; tap_node(reach("Sticker", False)); until("Das Album", lambda: find("Meine Sticker")); time.sleep(1); picture("04-album"); assert find("Noch nicht gesammelt", False), "Die leeren Plätze im Album fehlen"; print("Sticker:", n); home()
def word():
    """Ein Wort aus Buchstaben, dazwischen das Fragezeichen."""
    open_task("Wörter bauen"); picture("05-wort"); end = time.time() + 240
    while not (progress() or 0):
        assert time.time() < end, f"Das Wort wird nicht fertig, zu lesen ist {texts()}"; letters = [n for n in screen() if (n.get("text") or n.get("content-desc") or "").startswith("Buchstabe ") and n.get("enabled") != "false"]
        for n in letters: tap_node(n); time.sleep(.7)
        time.sleep(1)
    until("Das nächste Wort steht da", lambda: any("Buchstabe " in t for t in texts()) and find("Spiel erklären")); time.sleep(3); tap("Spiel erklären"); until("Die Erklärung noch einmal", lambda: find("Weiterspielen")); time.sleep(1.2); picture("06-erklaerung"); tap("Weiterspielen"); until("Zurück beim Wort", lambda: find("Aufgabe nochmal anhören")); home()
def parents():
    home(); x1, y1, x2, y2 = box(reach("Für Eltern: gedrückt halten", False)); shell(f"input swipe {(x1 + x2) // 2} {(y1 + y2) // 2} {(x1 + x2) // 2} {(y1 + y2) // 2} 2200"); until("Die PIN wird verlangt", lambda: find("Eltern-PIN")); assert not find("Einstellungen"), "Die Seite der Eltern ist schon ohne PIN zu sehen"
    picture("07-pin"); pin("2580"); until("Die Seite der Eltern", lambda: find("Einstellungen")); time.sleep(1); picture("08-eltern"); home()
def outward():
    """Die Home-Taste, und über das Symbol zurück: Wie bei den anderen Spielen steht man wieder auf der Seite „Spielen“."""
    home(); leave(); enter(); shell("input keyevent 3"); time.sleep(3); open_app(); until("Zurück bei den Spielen", lambda: find(T) and not find("Plus", False)); picture("09-zurueck")
def killed():
    """Die App verschwindet: Sterne und Sticker sind danach dieselben."""
    enter(); open_task("Zählen"); was = checked(T); to_cards(); enter(); assert save(T) == was, f"Der Spielstand hat sich geändert:\n{was[:800]}\n--- jetzt\n{save(T)[:800]}"; home()
def quick():
    leave(); scroll_to(T); x1, y1, x2, y2 = box(find(T)); at = f"{(x1 + x2) // 2} {(y1 + y2) // 2}"; shell(f"input tap {at}; input tap {at}"); until("Die Sternenreise ist offen", lambda: front(T) and not unread(), 60); assert pages(T) == 1, f"{pages(T)} Seiten der Sternenreise sind offen"
def fold():
    open_task("Zählen"); was = progress()
    def answer(): n = next(iter(answers(screen()).values()), None); tap_node(n) if n else None
    spiele.folded(T, answer, lambda: until("Die Aufgabe ist noch offen", lambda: (p := progress()) is not None and p >= was and find("Aufgabe nochmal anhören")), "12-klappen")
def evening():
    """Ein Abend mitten in einer Aufgabe: noch drei Minuten und fünf Sekunden."""
    nearly_over(); to_cards(); enter(); open_task("Zählen"); said = False; end = time.time() + 14 * 60; last = time.time()
    while not find("Jetzt landet die Rakete", False):
        assert time.time() < end, f"Nach 14 Minuten ist es noch nicht Nacht. Satz gesehen: {said}, zu lesen {texts()}"; seen = named()
        if not said and any(SOON[T] in t for t in seen): said = True; print("ok   Der Satz vom Feierabend steht da", flush=True); picture("20-feierabend")
        if time.time() - last > 20 and (n := seen.get("Aufgabe nochmal anhören")) is not None: last = time.time(); tap_node(n)
        time.sleep(1.5)
    assert said, "Es wurde Nacht, ohne dass der Satz vom Feierabend zu sehen war"; time.sleep(4); picture("22-nacht"); assert not find("Weiterspielen"), "Nach Feierabend lässt sich noch weiterspielen"; tap("Fertig"); until("Zurück bei den Spielen", outside); scroll_to(ASLEEP[T], False); picture("23-karte-schlaeft"); unlimited(); to_cards()
def begin():
    """Der Anfang, und einmal ohne jede Verbindung nach draussen gezählt."""
    print("Webansicht:", shell("dumpsys package com.google.android.webview | grep -m1 versionName").strip()); print(adb("install", "-r", APK))
    if PLACE_NAME == "tablet": shell("wm size 800x1280"); shell("wm density 213"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); time.sleep(3)
    prepare(); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()
    global before; before = len(open(LOG).readlines()); shell("settings put global animator_duration_scale 1"); enter(); picture("01-start"); time.sleep(12); shell("input keyevent 3"); stored("Die Spielzeit ist gemerkt", lambda: '"kids":{"' in inside(f"cat {HOME}/zeit.json"), 40); unlimited(); to_cards(); enter()
def wilder(): enter() if not front(T) else home(); weigh("Sternenreise offen"); time.sleep(20); wild(T, MINUTES, enter); weigh("Sternenreise nach dem wilden Spielen"); picture("30-wild"); checked(T); to_cards(); enter(); leave()

if __name__ == "__main__":
    if not step("Sternenreise: anmelden, Kinderprofil, öffnen", begin): finish()
    again = lambda: (to_cards(), enter())
    for what, act in (("Die Erzählerin spricht", voice), ("Eine ganze Runde Zählen", whole_round), ("Das Album", album), ("Ein Wort bauen", word), ("Für Eltern", parents), ("Letzte Apps, Bildschirm aus und an", lambda: spiele.pause_and_return(T)), ("Hinaus und mit der Home-Taste", outward), ("Abgeschossen", killed), ("Zwei schnelle Tipps auf die Karte", quick)): step(f"Sternenreise: {what}", lambda: (act(), healthy()), again)
    if PLACE_NAME == "fold": step("Sternenreise: klappen in der Aufgabe", fold, lambda: (swing(180, 180), again()))
    step("Sternenreise: nichts Persönliches im Protokoll", lambda: discreet(T)); print("Anfragen während der Sternenreise:", *open(LOG).readlines()[before:][:5])
    step("Sternenreise: wildes Tippen", wilder, to_cards); step("Sternenreise: fünfmal auf und zu", lambda: (to_cards(), spiele.round_trips(T)), to_cards)
    if PLACE_NAME == "handy": step("Sternenreise: ein Abend", evening, lambda: (unlimited(), to_cards()))
    step("Sternenreise: zum Schluss", healthy); finish()
