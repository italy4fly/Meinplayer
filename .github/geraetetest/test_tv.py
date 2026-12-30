"""Bedient die TV-App im Android-TV-Emulator nur mit Tasten, wie mit der Fernbedienung der Box."""
import re, time, urllib.parse, urllib.request
from handgriffe import *
from belastung import endurance

KEYS = dict(hoch=19, runter=20, links=21, rechts=22, ok=23, zurueck=4, programm_hoch=166, play=85, loeschen=67)

def press(*names):
    for n in names: shell(f"input keyevent {KEYS[n]}"); time.sleep(0.35)

def label(nodes, n):
    """Text der gewählten Stelle samt allem, was darin liegt."""
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n["bounds"]))
    out = []
    for m in nodes:
        a, b, c, d = map(int, re.findall(r"\d+", m["bounds"]))
        if a >= x1 and b >= y1 and c <= x2 and d <= y2: out += [m.get("text", ""), m.get("content-desc", "")]
    return " ".join(t for t in out if t)

def focus():
    nodes = screen()
    f = [n for n in nodes if n.get("focused") == "true" and "ComposeView" not in n.get("class", "")]
    return label(nodes, f[-1]) if f else ""

def focus_on(text): until(f"Fokus auf „{text}“", lambda: text in focus())

def move(key, text):
    def probe():
        if text in focus(): return True
        press(key)
    until(f"mit {key} zu „{text}“", probe)

def number(kind): return len(requests(f"/{kind}/"))

install()
assert "app.meinplayer.tv" in shell("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER"), "fehlt auf dem TV-Startbildschirm"
shell("am start -W -n app.meinplayer.tv/app.meinplayer.tv.TvActivity")
intro()

# Anmelden wie vom Handy aus: Code ablesen, Nachricht des Anbieters einfügen
code = until("Code zum Anmelden", lambda: next((n["text"] for n in screen() if re.fullmatch(r"Code: \d{4}", n.get("text", ""))), None))[-4:]
shot("01-anmelden")
adb("forward", "tcp:8899", "tcp:8899")
assert "Fernseher anmelden" in urllib.request.urlopen(f"http://127.0.0.1:8899/?code={code}").read().decode()
form = urllib.parse.urlencode({"code": code, "text": "Benutzername: anna\nPasswort: geheim\nServer: http://10.0.2.2:18080"}).encode()
assert "Fertig" in urllib.request.urlopen("http://127.0.0.1:8899/", form, timeout=40).read().decode()

until("Startseite", lambda: find("Jetzt im Fernsehen"), 60)
focus_on("Das Erste")
until("Echtes Programm auf der Startseite, ohne den Anbieter", lambda: any(re.search(r"\d\d:\d\d – \d\d:\d\d", n.get("text")) for n in screen()), 90)
shot("02-start")

# Live-TV und Umschalten
press("links"); move("runter", "Live-TV"); press("ok")
until("Senderliste", lambda: find("Alle Sender"))
focus_on("Das Erste")
shot("03-live")
press("ok")
until("Stream läuft", lambda: number("live") > 0)
until("Ton beim Sender (MP2)", sounding)
time.sleep(6); shot("04-player")
assert not find("Nochmal versuchen"), "Live-Bild startet nicht"
press("programm_hoch"); until("ZDF", lambda: find("ZDF"))
# RTL ist in bester Qualität offline, die App weicht von selbst aus.
press("hoch"); until("RTL", lambda: find("RTL")); time.sleep(6)
assert not find("Nochmal versuchen"), "Ausweichen auf die andere Qualität klappt nicht"
press("links"); focus_on("RTL"); shot("05-senderliste")
press("runter", "ok"); until("SAT.1", lambda: find("SAT.1"))
press("ok"); focus_on("Senderliste"); shot("06-bedienung")
press("zurueck"); time.sleep(1); press("zurueck")
until("zurück in der Liste", lambda: find("Alle Sender"))
focus_on("Das Erste")

# Film: abspielen, spulen, verlassen, weiterschauen
press("links", "links"); move("runter", "Filme"); press("ok")
until("Filme", lambda: find("Alle Filme"))
focus_on("Manitu"); press("ok")
focus_on("Abspielen"); shot("07-film")
# Ähnliche Filme stehen darunter: hinunter, einen öffnen, und Zurück führt genau dorthin zurück.
until("Ähnliche Filme", lambda: find("Mehr wie dieser")); press("runter"); time.sleep(1)
alike = until("Ein ähnlicher Film ist gewählt", lambda: (f := focus()) and "Abspielen" not in f and f); shot("07b-aehnliche")
press("ok"); focus_on("Abspielen"); press("zurueck"); until("Zurück beim ähnlichen Film", lambda: set(focus().split()) == set(alike.split()))
press("hoch"); focus_on("Abspielen")
press("ok")
until("Film läuft", lambda: number("movie") > 0); until("Ton beim Film (AC-3)", sounding); time.sleep(5)
press("rechts", "rechts", "rechts", "rechts"); shot("08-spulen"); time.sleep(4)
def position():
    m = next((re.fullmatch(r"Position (\d+):(\d+)", n.get("content-desc", "")) for n in screen() if n.get("content-desc", "").startswith("Position ")), None)
    return int(m[1]) * 60 + int(m[2]) if m else 0
press("ok"); until("Pause", lambda: find("Abspielen")); shot("09-pause")
assert position() >= 40, f"viermal rechts spult nicht 40 Sekunden: {position()}"
press("ok"); time.sleep(3)
until("Film verlassen", lambda: find("Merken") or press("zurueck"))
until("Weiterschauen gemerkt", lambda: find("Weiterschauen ab", False)); shot("10-weiterschauen")
press("zurueck"); focus_on("Manitu")

# Filme durchblättern, so ungeduldig wie im echten Leben: Die Leiste darf nie von selbst über den Filmen aufgehen.
RAIL = {"Start", "Live-TV", "Filme", "Serien", "Suche", "Einstellungen", "Ich", ""}
def burst(*names): shell("input keyevent " + " ".join(str(KEYS[n]) for n in names))
def leftover():
    f = focus().strip()
    return f in RAIL or len(set(f.split())) == 1 and f.split()[0] in RAIL
def in_films(what):
    time.sleep(1.5)
    if leftover(): time.sleep(2)
    if leftover(): shot("fehler-leiste"); raise SystemExit(f"FEHLT: nach {what} steht der Fokus auf „{focus()}“ statt in den Filmen")
    print("ok  ", what, flush=True)
in_films("Zurück aus dem Film")
for n in range(6):
    burst(*["runter"] * 15); in_films(f"15-mal runter ({n})")
    burst("ok"); time.sleep(0.2 * n); burst("zurueck"); time.sleep(1)
    if find("Merken"): burst("zurueck")
    if not find("Alle Filme"): raise SystemExit("FEHLT: Filmliste nach dem Zurück")
    # Kam das Zurück vor dem Öffnen an, steht man zu Recht auf der Leiste: Rechts muss dann immer zurückführen.
    if leftover(): burst("rechts")
    in_films(f"Film auf und gleich wieder zu ({n})")
burst(*["hoch"] * 100); in_films("ganz nach oben")
shot("12-filme")
for n in range(4):
    burst("zurueck"); until("Leiste", leftover); burst("runter", "ok"); time.sleep(0.5 * n)
    until("zurück zur Leiste", lambda: leftover() and focus() or press("links")); move("hoch", "Filme"); press("ok")
    until("wieder in den Filmen", lambda: find("Alle Filme") and not leftover())

# Suche mit den Tasten auf dem Bildschirm
burst("zurueck"); until("Leiste", leftover); move("runter", "Suche"); press("ok"); focus_on("A")
# Sendungen kommen aus dem echten Programm. Jeder grosse Sender zeigt in den nächsten Tagen eine Tagesschau.
shell("input text tagesschau"); until("Sendungen in der Suche", lambda: find("Im Fernsehen"), 90)
until("Auf einer Sendung", lambda: "agesschau" in (f := focus()) or press("runter" if "Filtern" in f else "rechts")); time.sleep(1); shot("11b-fernsehen")
# Läuft sie gerade, öffnet sich gleich das Bild, sonst das Programm des Senders. Beides ist richtig, je nach Uhrzeit.
show = focus(); live = number("live"); press("ok"); until("Sender dazu", lambda: number("live") > live or find("Live ansehen")); time.sleep(7); press("zurueck")
until("Zurück bei der Sendung", lambda: focus()[:10] == show[:10])
until("Wieder auf den Tasten", lambda: (f := focus()).split()[:1] == ["A"] or f and press("links"))
burst(*["loeschen"] * 12); until("Suche leer", lambda: find("Wonach ist dir?")); focus_on("A")
press("rechts", "rechts", "rechts", "ok"); until("Treffer", lambda: find("Das Boot")); shot("11-suche")

# Fernseher aus: kein Stream läuft weiter, und beim Wiederkommen ist alles noch da
shell("input keyevent 3"); time.sleep(3)
shell("am start -W -n app.meinplayer.tv/app.meinplayer.tv.TvActivity")
until("Suche noch offen", lambda: find("Das Boot"))

# Profile mit einem zweiten Gerät abgleichen
peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")
burst("zurueck"); until("Leiste", leftover); move("runter", "Einstellungen"); press("ok"); focus_on("Inhalte aktualisieren")
move("runter", "Geräte abgleichen"); press("ok"); focus_on("Code auf dem Fernseher zeigen"); shot("13-abgleich")
press("ok"); until("Fernseher zeigt einen Code", lambda: any(re.fullmatch(r"\d{3} \d{3}", n.get("text", "")) for n in screen())); shot("14-code")
press("ok"); move("runter", "Code eingeben"); press("ok")
code = peer.code()
until("Ziffern", lambda: find("Sechs Ziffern", False)); shell(f"input text {code}")
until("Code getippt", lambda: find(f"Eingabe: {code}", False) or find(code, False))
move("runter", "Verbinden"); press("ok")
until("Frage, wer das ist", lambda: find("Wer ist „Ich“?")); focus_on("Stefan"); shot("15-wer"); press("ok")
focus_on("Fertig"); press("ok"); focus_on("Jetzt abgleichen"); shot("16-geraete")
until("Gegenstelle kennt den Fernseher", peer.sees("GERAETE", ":8898"))
until("Fortschritt kommt drüben an", lambda: "movie:" in peer.last("FAVORITEN").split("WEITER")[-1])
peer.say("zugang bert bertgeheim http://10.0.2.2:18080")
reached(peer, "Gegenstelle erreicht den Fernseher von sich aus")
until("Zugänge sind auf beiden Geräten", peer.sees("ZUGAENGE", "TEILEN true"))
peer.say("jetzt"); until("Auch der Zugang des Fernsehers ist drüben", lambda: "anna" in peer.last("ZUGAENGE") and "bert" in peer.last("ZUGAENGE"))
peer.close()
press("zurueck"); until("Einstellungen", lambda: find("Inhalte aktualisieren", False))
until("Zwei Zugänge in den Einstellungen", lambda: find("Zugang 2") or press("runter")); shot("17-zugaenge")
busy("anna"); press("zurueck"); until("Suche", lambda: find("Das Boot")); until("Leiste", lambda: leftover() and focus() or press("links")); move("hoch", "Live-TV"); press("ok"); until("Senderliste", lambda: find("Alle Sender")); focus_on("Das Erste"); press("ok")
until("Läuft über den freien Zugang", lambda: requests("/live/bert/") and sounding()); shot("18-freier-zugang")
press("zurueck"); busy(); until("zurück in der Liste", lambda: find("Alle Sender"))
assert not crashes(), "\n".join(crashes())
endurance("app.meinplayer.tv", "app.meinplayer.tv.TvActivity", tv=True)
print("ALLES OK")
