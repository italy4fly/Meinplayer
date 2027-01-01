"""Spielstände und Spielzeit auf zwei Geräten, am Handy und Fold: hin, her, getrennt gebaut, mitten im Empfangen abgewürgt. Die Gegenstelle (Peer.kt) ist das zweite Gerät. Aufruf wie test.py
Jeder Abschnitt fängt bei sich selbst an: Scheitert einer, sagen die anderen trotzdem etwas."""
from spielstand import *

print(adb("install", "-r", APK)); prepare(); assert VERSION in version()
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()
peer = couple(); peer.spielbuch()
peer.call("Die Gegenstelle kennt Mia", lambda: "Mia" in peer.last("FAVORITEN") and peer.count("SPIELBUCH Mia"))
GATE = "Mit dem Stand vom Gegenstelle weiterspielen?"

def out():
    """Bauen, mitten im Spiel auf Home: Der Stand kommt auf dem anderen Gerät an."""
    as_mia(); build(); built = save("klotzhafen"); assert town(built).count(";") >= 1, f"Gebaut ist fast nichts: {built[-200:]}"
    home = time.time(); shell("input keyevent 3"); time.sleep(3); mine = sha("klotzhafen"); assert front("Launcher") or not front(PKG), "Home führt nicht aus dem Spiel"
    # Von sich aus meldet sich die App beim Hinausgehen noch einmal. Ob das zu Hause immer reicht, zeigen nur echte Geräte; hier steht im Protokoll, ob es so war.
    alone = False
    while time.time() - home < 25 and not alone: alone = mine in peer.zeige("Mia", "klotzhafen").shas; time.sleep(1)
    print(f"AUFGEZEICHNET Home im Spiel: Der fertige Stand war {'nach %.0f s von selbst drüben' % (time.time() - home) if alone else 'nach 25 s noch nicht drüben'}", flush=True)
    if not alone: open_app()
    peer.call("Genau der gebaute Stand ist drüben", lambda: peer.zeige("Mia", "klotzhafen").shas == [mine])
    got = peer.zeige("Mia", "klotzhafen"); print(got); assert not got.aside and "im Hafen" in got.open[0][2], f"Er beschreibt sich falsch: {got}"
    assert peer.zeige("Mia", "klotzhafen").open[0][1].startswith(("Handy", "Tablet", "Fold")), f"Unerwarteter Gerätename: {got}"
step("Bauen, Home im Spiel, der Stand kommt drüben an", out)

def recorded():
    as_mia(); open_game("klotzhafen"); tap("Los"); time.sleep(4); record_return("Handy Klotzhafen", icon)
step("Home und App-Symbol im Spiel (nur aufgezeichnet)", recorded)

def night(): return find("Tschüss") and not find("Weiterbauen")
def evening():
    """Das Spiel ist offen: Woanders wurde die Zeit verbraucht, hier wird es Abend. Zehn Minuten von dort, und hier wird es wieder Tag."""
    as_mia(); open_game("klotzhafen"); tap("Los"); until("Im Hafen", lambda: find("Pause")); shot("zeit-1-tag")
    peer.zeit("Mia", "30"); peer.call("Mit den Minuten von drüben wird es hier Abend", night, 240); shot("zeit-2-abend")
    time.sleep(8); assert night(), "Der Abend ist von selbst wieder vorbei"
    peer.zeit("Mia", "zehn"); peer.call("„Heute noch 10 Minuten“ von drüben weckt den Hafen", lambda: find("Weiterbauen"), 120); shot("zeit-3-morgen")
    tap("Weiterbauen"); until("Es geht weiter", lambda: find("Pause") and not find("Tschüss")); time.sleep(8); assert find("Pause") and not night(), "Nach dem Aufwachen schläft der Hafen gleich wieder ein"
    leave()
step("Spielzeit von anderswo bei offenem Spiel", evening)
peer.zeit("Mia", "grenze 240"); time.sleep(1)  # Ab hier soll es nirgends mehr Abend werden.

def under(text, button):
    """Der Knopf in der Karte, die mit [text] anfängt. Auf kleinen Bildschirmen liegt er vielleicht noch unter dem Rand."""
    def probe():
        nodes = screen(); top = lambda n: int(re.findall(r"\d+", n["bounds"])[1]); at = [top(n) for n in nodes if n.get("text") == text]
        hits = [n for n in nodes if at and n.get("text") == button and top(n) > at[0]]
        if hits: return min(hits, key=top)
        w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1]); shell(f"input swipe {w // 2} {h * 7 // 10} {w // 2} {h * 5 // 10} 500")
    return until(f"„{button}“ unter „{text}“", probe)
def choice():
    """Getrennt gebaut: Nichts geht verloren, gewählt wird hinter der PIN, und der andere kommt zurück."""
    as_mia(); mine = sha("klotzhafen"); assert save("klotzhafen"), "Hier wurde noch nichts gebaut"
    peer.call("Die Gegenstelle hat den Stand von hier", lambda: peer.zeige("Mia", "klotzhafen").shas == [mine])
    other = peer.stand("Mia", "klotzhafen", harbour(9), apart=True)
    peer.call("Beide Stände sind im Buch des Handys", lambda: other.encode() in inside("spielbuch.json")); scroll_to(SECOND, False); shot("wahl-1-kind")
    assert sha("klotzhafen") == mine, "Ungefragt liegt ein anderer Stand im Spiel"
    as_parent(); settings(TWICE); assert find("Im Klotzhafen wurde auf zwei Geräten gespielt. Beide sind noch da.", False), "Der Satz unter dem Eintrag fehlt"; shot("wahl-2-einstellungen")
    tap(TWICE); until("Erst die Eltern-PIN", lambda: find("Vier Ziffern", False)); assert not find(WHICH), "Die Wahl steht ohne PIN da"; pin("2580")
    until("Beide Stände stehen zur Wahl", lambda: find(WHICH) and find("Von der Gegenstelle") and find("Vom Gegenstelle")); time.sleep(1); shot("wahl-3-karten")
    tap_node(under("Von der Gegenstelle", "Mit diesem weiterspielen")); until("Rückfrage", lambda: find(GATE)); shot("wahl-4-rueckfrage"); tap("Weiterspielen")
    until("Erledigt", lambda: find("Erledigt.", False)); until("Im Spiel liegt jetzt der gewählte Stand", lambda: sha("klotzhafen") == other); tap("Fertig")
    def kept(now, aside): z = peer.zeige("Mia", "klotzhafen"); return z.shas == [now] and [s for s, *_ in z.aside] == [aside]
    peer.call("Drüben gilt dasselbe, der andere ist aufgehoben", lambda: kept(other, mine))
    assert not find(TWICE), "Nach der Wahl steht die Frage noch da"
    scroll_to(KEPT); assert find("Ein Stand zum Zurückholen", False), "Unter dem Eintrag steht nicht, dass einer da ist"
    tap(KEPT); unlock(); until("Der andere liegt dort", lambda: find("Klotzhafen für Mia") and find("Zurückholen")); time.sleep(1); shot("wahl-5-aufgehoben")
    tap("Zurückholen"); until("Rückfrage", lambda: find("Abbrechen") and find("Der jetzige Stand wird dafür aufgehoben.", False)); tap("Zurückholen")
    until("Der eigene Stand ist zurück, Byte für Byte", lambda: sha("klotzhafen") == mine); shot("wahl-6-zurueck")
    texts = sums("spielbuch/*.txt"); print("Aufgehobene Texte:", sorted(texts)); assert {mine + ".txt", other + ".txt"} <= set(texts), "Ein Stand fehlt auf dem Gerät"
    peer.call("Und drüben ist es auch so", lambda: kept(mine, other))
step("Getrennt gebaut, wählen, zurückholen", choice)

def level(what):
    """Wartet, bis beide Geräte denselben einen Stand haben und er auch im Spiel liegt. Erst dann darf die Gegenstelle weiterbauen, sonst wüsste sie nicht, wovon. Gibt seine Prüfsumme zurück."""
    def one():
        mine = [s for _, s in heads("klotzhafen")]; return mine[0] if len(mine) == 1 and peer.zeige("Mia", "klotzhafen").shas == mine and sha("klotzhafen") == mine[0] else None
    try: return peer.call(what, one)
    except SystemExit:
        mine, there = [s for _, s in heads("klotzhafen")], peer.zeige("Mia", "klotzhafen"); state = f"auf dem Handy {[s[:8] for s in mine]}, im Spiel {sha('klotzhafen')[:8]}, drüben {there}"
        raise SystemExit(f"FEHLT: {what}: " + ("Es sind ZWEI STÄNDE nebeneinander entstanden, obwohl niemand getrennt gebaut hat: " if max(len(mine), len(there.open)) > 1 else "Die Geräte werden nicht gleich: ") + state)
def alone():
    """Ein gemeinsamer Anfang, was auch immer vorher geschah: mehrere offene Stände werden einer, und ohne einen kommt einer von drüben."""
    peer.meet("Die Gegenstelle weiss, was es hier gibt"); z = peer.zeige("Mia", "klotzhafen")
    if len(z.open) > 1: print("Noch von vorher offen, die Gegenstelle wählt:", z, flush=True); peer.ask("waehle Mia klotzhafen", "GEWAEHLT ")
    elif not z.open: print("Noch nichts gebaut, die Gegenstelle fängt an", flush=True); peer.stand("Mia", "klotzhafen", harbour(4))
    return level("Beide Geräte fangen mit demselben Stand an")
def torn():
    """Die App stirbt, während ein grosser Stand ankommt: Danach liegt der alte oder der neue da, nie ein halber.
    Ein Tor zwischen den Geräten hält die Übertragung nach so vielen Bytes an, dort stirbt die App sicher mittendrin. Danach geht es in feinen Schritten ab dem letzten Byte, da schreibt sie. Beim letzten Mal stirbt sie, sobald der neue im Spiel liegt."""
    as_mia(); last = alone(); gate = Gate(); seen = []; sent = 0
    def kill(cut, wait):
        """@return was danach im Spiel lag; None = Der Stand kam an diesem Mal auf einem anderen Weg, weil die App gerade selbst anrief."""
        nonlocal last, sent
        # Jedes Mal eine andere Stadt: Steht im Spiel schon dieselbe, lässt die App die Datei in Ruhe, auch wenn nur der Rückgängig-Pfeil anders wäre.
        sent += 1
        # Ein früherer Stand aus lauter Unbekanntem macht die Datei gross. Das Spiel überliest ihn, und zusammendrücken lässt er sich nur auf 450000 Bytes.
        gate.ready(cut); new = peer.stand("Mia", "klotzhafen", harbour(5 + sent % 8, os.urandom(450_000).hex())); peer.say("jetzt"); end = time.time() + 60; asked = time.time(); around = False
        while not gate.hit.wait(.5) and not around:
            if time.time() > end: raise SystemExit(f"FEHLT: Der grosse Stand macht sich in einer Minute nicht auf den Weg: {peer.last('ERREICHT')}")
            if time.time() - asked > 8: around = new in [s for _, s in heads("klotzhafen")]; peer.say("jetzt"); asked = time.time()
        if cut: time.sleep(.3)
        elif wait is None:
            while sha("klotzhafen") != new and time.time() < end: pass
        elif not around: time.sleep(max(0, gate.at + wait - time.time()))
        late = time.time() - gate.at; shell(f"am force-stop {PKG}"); gate.release(); time.sleep(.5); got = sha("klotzhafen")
        where = "auf anderem Weg gekommen" if around else f"nach {gate.sent} Bytes angehalten" if cut else f"{late:.2f} s nach dem letzten von {gate.sent} Bytes"
        print(f"Abgewürgt, {where}: im Spiel liegt {'der neue' if got == new else 'der vorige' if got == last else 'KAPUTT'}", flush=True)
        assert got in (last, new), f"Nach dem Abwürgen ({where}) liegt ein Stand da, den es nie gab: {len(save('klotzhafen'))} Bytes, Anfang {save('klotzhafen')[:40]}"
        json.loads(inside("spielbuch.json")); half = {f: s for f, s in sums("spielbuch/*.txt").items() if f != s + ".txt"}; assert not half, f"Halbe Texte im Spielbuch ({where}): {half}"
        result = None if around or cut and got == new else "neu" if got == new else "vorher"
        open_app(); until("Die App startet danach wie immer", lambda: front("MainActivity") and find("Klotzhafen", False) or find("Spielen") and tab("Spielen"), 60)
        last = level("Danach kommt der neue ganz an"); assert last == new, f"Statt des neuen gilt {last[:8]}"
        return result
    try:
        for cut, wait in [(60_000, 0), (250_000, 0), (440_000, 0)] + [(None, w) for w in (0, .05, .1, .2, .4, .8, None)]:
            r = kill(cut, wait)
            if r is None: print("Das sagt nichts, noch einmal", flush=True); r = kill(cut, wait)
            seen.append(("mitten" if cut else "danach", r))
    finally: gate.close()
    print("Im Spiel nach dem Abwürgen:", seen)
    assert ("mitten", "vorher") in seen, "Kein einziges Mal starb die App mitten in der Übertragung: So sagt diese Prüfung nichts"
    assert ("danach", "neu") in seen, "Kein einziges Mal lag danach der neue Stand da: So sagt diese Prüfung nichts"
    # So viele Klötze hatte oben keine.
    small = peer.stand("Mia", "klotzhafen", harbour(13)); assert level("Ungestört kommt der nächste ganz an") == small
    told = adb("logcat", "-d", "-s", "MeinPlayer"); assert "unlesbar" not in told and "wiederhergestellt" not in told, "Die App musste etwas flicken:\n" + "\n".join(l for l in told.splitlines() if "Spiel" in l)
    open_game("klotzhafen"); tap("Los"); time.sleep(4); shot("abgewuergt"); leave()
step("App beim Empfangen abgewürgt", torn)

step("Alle Spiele nur öffnen und schliessen", lambda: untouched(peer))

def silent():
    """Weder Namen noch Inhalte gehören ins Protokoll des Geräts."""
    lines = [l for u in uids() for l in adb("logcat", "-d", "-v", "time", f"--uid={u}").splitlines()]; assert len(lines) > 20, f"Nur {len(lines)} Zeilen: So sagt die Prüfung nichts"
    words = [r"\bMia\b", r"\bStefan\b", "geheim", "klotzhafen 1", "heldenkino 1", "inselretter 1", "wuerfelwelt 1", "sternenreise 1", "Von der Gegenstelle", "Teile? im Hafen", r"\d+,[slwrtbgako],\d,\d+;\d+,"]
    bad = [f"{w}: {l[:160]}" for w in words for l in lines if re.search(w, l)]
    print(f"{len(lines)} Zeilen der App geprüft"); assert not bad, "Im Protokoll steht, was dort nicht hingehört:\n" + "\n".join(bad[:10])
step("Keine Namen und Spielstände im Protokoll", silent)

peer.close(); all_good()
