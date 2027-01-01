"""Bedient die fertige APK auf einem echten Android (Emulator) wie ein Mensch. Aufruf: test.py <apk> <Ausgabeordner> <Server-Log>"""
from handgriffe import *
from belastung import endurance

def open_app():
    """Wie ein Tipp auf das App-Symbol. Ohne -W, das bleibt auf Android 8 aus dem Bild-im-Bild heraus hängen."""
    shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.meinplayer/.MainActivity")

def playing():
    """Läuft wirklich etwas? Die Medien-Sitzung meldet Zustand 3 (PLAYING) und das System gibt Ton der App aus."""
    s = shell("dumpsys media_session")
    s = s[s.find("app.meinplayer"):] if "app.meinplayer" in s else ""
    return re.search(r"state=(PLAYING\(3\)|3)\b|state=PLAYING", s) is not None

def pinned():
    s = shell("dumpsys activity activities")
    # Android 8 kennt nur Stapel Nummer 4, neuere Versionen nennen den Modus beim Namen.
    return any("app.meinplayer" in l and "pinned" in l for l in s.splitlines()) or re.search(r"Stack #4:(?:(?!Stack #).)*app\.meinplayer", s, re.S)

def sound():
    uid = re.search(r"(?:userId|appId)=(\d+)", shell("dumpsys package app.meinplayer")).group(1)
    return any("state:started" in l and f"/{uid}/" not in l and (f"u/pid:{uid}/" in l) for l in shell("dumpsys audio").splitlines())

def upright():
    """Steht das Bild hochkant? Das weiss dieselbe Auskunft, aus der auch die Texte kommen."""
    screen(); return re.search(r'<hierarchy rotation="[02]"', adb("exec-out", "cat", "/sdcard/u.xml")) is not None

def finish(what, film=False):
    """Zurück macht das Bild klein, erst das X beendet die Wiedergabe."""
    # Bei einem Film läuft die Zeit mit, und solange sich etwas bewegt, sieht dieser Test nichts: darum zuerst anhalten.
    if film: shell("input keyevent 127"); until("Film angehalten", lambda: not playing())
    shell("input keyevent 4"); until("Zurück macht das Bild klein", lambda: find("Kleines Bild", False))
    if not film: until("Klein läuft der Sender weiter", playing)
    until("Mit dem kleinen Bild steht das Handy hochkant", upright)
    shot(f"klein-{what}"); tap("Beenden"); until("Das X beendet die Wiedergabe", lambda: not playing() and not find("Kleines Bild", False))

install()
if os.path.exists("MeinPlayer-3.2.apk"): update_from_old(open_app)
opened = time.time(); open_app()
intro()
enter_link()
shot("1-login")
sign_in()
until("Begrüßung auf der Startseite", greeted)
shot("2-start")
scroll_to("Das Erste")

def laughing():
    """Dieser Anbieter nennt in seinen Listen kein Genre. Die App weiss es selbst und fragt ihn nicht danach."""
    before = details(); tap("Suche"); until("Suchseite", lambda: find("Wonach ist dir?")); tap("Zum Lachen")
    until("Lustige Filme", lambda: find("Zum Lachen entfernen") and find("Good Bye Lenin", False)); time.sleep(8); shot("2b-zum-lachen")
    assert not find("Das Boot", False) and not find("Nosferatu", False), "Auch Filme, die nicht zum Lachen sind"; no_details(before, opened)
    tap("Zum Lachen entfernen"); until("Wieder die Suchseite", lambda: find("Wonach ist dir?"))
step("„Zum Lachen“, ohne den Anbieter zu fragen", laughing)

tap("Live-TV")
until("Senderliste", lambda: find("ZDF"))
assert not find("BBC", False), "Fremdsprachiger Sender sichtbar"
shot("3-live")
until("Echtes Programm ohne den Anbieter", lambda: find("noch ", False) and find("Danach", False), 90)
shot("3a-programm")
tap("Programm von ZDF"); until("Seite des Senders", lambda: find("Live ansehen")); shot("3c-sender")
assert not playing(), "Das Programm anzusehen darf nichts einschalten"
tap("Zurück")
tap_node(until("Taste 20:15", lambda: find("20:15") or find("Morgen 20:15")))  # abends heißt sie so
def evening():
    """In mindestens zwei Zeilen steht die Sendung, die um 20:20 läuft, nach der Uhr des Geräts. Läuft sie schon, sagt die Zeile nicht von wann bis wann, sondern wie lange noch.
    Das hängt an der Sendung und nicht an der Uhrzeit: Die Uhr des Emulators geht nach Weltzeit, deutsche Sender beginnen ihren Abend darum schon um 18:15 oder 19:15."""
    h, m = map(int, shell("date +%H:%M").strip().split(":")); now = h * 60 + m; goal = 20 * 60 + 20; tomorrow = h >= 22
    def fits(t):
        if r := re.match(r"(\d\d):(\d\d) – (\d\d):(\d\d)", t):
            a, b, c, d = map(int, r.groups()); start, end = a * 60 + b, c * 60 + d
            return start <= goal < (end if end > start else end + 24 * 60)
        # „3 Std.“ ist auf die halbe Stunde gerundet. Nach 20:20 läuft die Sendung noch, wenn überhaupt etwas übrig ist.
        r = re.match(r"noch (\d+) (Min|Std)", t)
        return r is not None and not tomorrow and now + (int(r[1]) + 1 if r[2] == "Min" else int(r[1]) * 60 + 30) > goal
    return sum(fits(n.get("text") or "") for n in screen()) >= 2
until("Abendprogramm", evening)
shot("3b-abend")
tap("Jetzt")
until("Wieder das laufende Programm", lambda: find("noch ", False))
tap("Das Erste")  # Ein Tipp auf die Zeile schaltet ein
until("Sender läuft", playing)
until("Ton (MP2)", sound)
time.sleep(12)
assert playing(), "Wiedergabe ist stehen geblieben"
until("Der Sender ist auch zu sehen", lambda: lit("4-player"))

shell("input keyevent 3")
until("Bild im Bild", pinned)
time.sleep(2)
assert playing(), "Bild im Bild spielt nicht weiter"
shot("5-bild-im-bild")
open_app()
time.sleep(3)
until("Aus dem Bild im Bild wieder gross", playing)
shell("input keyevent 4"); until("Zurück macht das Bild klein", lambda: find("Kleines Bild", False)); time.sleep(3)
until("Klein läuft der Sender mit Ton weiter", lambda: playing() and sound())
tap("Filme"); until("Daneben lässt sich stöbern", lambda: find("Das Boot")); shot("5b-klein")
tap("Kleines Bild", False); until("Wieder gross", lambda: not find("Kleines Bild", False)); until("Auch gross läuft er noch", playing)
finish("sender"); tap("Live-TV")

scroll_to("RTL"); tap("RTL")
until("Ausweichen auf andere Qualität", lambda: playing() and requests("/21.ts") and requests("/20.ts"))
finish("ausweichen")

tap("Filme")
tap("Das Boot")
tap("Abspielen", False)
until("Film läuft", playing)
until("Ton (AC-3)", sound)
time.sleep(45)
assert playing(), "Film ist stehen geblieben"
until("Der Film ist auch zu sehen", lambda: lit("6-film"))
finish("film", film=True)
until("Fortsetzen angeboten", lambda: find("Weiterschauen", False) or find("Fortsetzen", False))
shot("7-fortsetzen")

# Suchen, was im Fernsehen kommt, und sich daran erinnern lassen: Danach steht ein Wecker im System.
tap("Suche"); until("Suchseite", lambda: find("Erinnerungen"))
tap_node(until("Suchfeld", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
shell("input text tagesschau"); until("Sendungen in der Suche", lambda: find("Im Fernsehen"), 90)
shell("input keyevent 66"); time.sleep(2); shot("7b-suche")
if not find(" erinnern", False) and find("Sendungen zeigen", False): tap("Sendungen zeigen", False)
scroll_to(" erinnern", False); tap(" erinnern", False); time.sleep(3)
allow = find("Allow") or find("Zulassen")
if allow: tap_node(allow); time.sleep(2)
assert "app.meinplayer.WECKER" in shell("dumpsys alarm"), "Kein Wecker gestellt"
tap("Suche löschen"); until("Erinnerung vorgemerkt", lambda: find("Eine Sendung vorgemerkt")); shot("7c-erinnerung")

shell("am force-stop app.meinplayer")
open_app()
until("Nach Neustart noch angemeldet, mit Weiterschauen", lambda: find("Weiterschauen"))
shot("8-neustart")

# Familie: Kind anlegen, Freigaben bestätigen, wechseln – und nach einem Neustart immer noch eingesperrt sein
def pin(digits):
    for d in digits: tap(d)

tap("Profil wechseln")
tap("Profil hinzufügen")
tap_node(until("Namensfeld", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
shell("input text Mia")
until("Name getippt", lambda: find("Mia"))
shell("input keyevent 111")
time.sleep(1)
scroll_to("Kind"); tap("Kind")
scroll_to("Weiter"); tap("Weiter")
until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580")
until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
until("Freigaben mit Vorschlag", lambda: find("KiKA"))
shot("9-freigaben")
tap("Freigeben")
until("Freigaben gespeichert", lambda: not find("Freigaben") and find("Weiterschauen"))
tap("Profil wechseln")
until("Wer schaut?", lambda: find("Wer schaut?"))
time.sleep(1)
shot("10-wer-schaut")
tap("Mia")
until("Kinderprofil", lambda: find(", Mia", False))
time.sleep(2)
shot("11-kinder")
shell("am force-stop app.meinplayer")
open_app()
until("Nach Neustart weiter im Kinderprofil", lambda: find(", Mia", False))
tap("Live-TV")
until("Nur freigegebene Sender", lambda: find("KiKA") and not find("RTL"))
tap("Filme")
until("Nur freigegebene Filme", lambda: find("Das Sams", False) and not find("Das Boot", False))
tap("Profil wechseln")
until("Kein Weg in die Einstellungen", lambda: find("Wer schaut?") and not find("Einstellungen"))
tap("Ich")
until("PIN-Abfrage", lambda: find("Vier Ziffern"))
pin("1111")
until("Falsche PIN abgelehnt", lambda: find("Das war nicht die richtige PIN."))
shot("12-pin")
pin("2580")
until("Zurück beim Erwachsenen", lambda: find("Start") and not find(", Mia", False))
tap("Filme")
until("Wieder alle Filme", lambda: find("Das Boot"))

# Profile mit einem zweiten Gerät abgleichen
peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")
def devices():
    tap("Profil wechseln"); tap("Einstellungen"); scroll_to("Geräte abgleichen"); tap("Geräte abgleichen")
connect("app.meinplayer", peer, devices)
until("Fortschritt und Kinderprofil kommen drüben an", lambda: "movie:" in peer.last("FAVORITEN").split("WEITER")[-1] and "Mia" in peer.last("FAVORITEN"))
reached(peer, "Gegenstelle erreicht die App von sich aus")
tap("Filme"); tap("Das Boot")
until("Favorit vom anderen Gerät", lambda: find("Gemerkt"))
shot("sync-4-favorit")

# Der andere Zugang kam vom zweiten Gerät. Schaut jemand über den eigenen, nimmt die App von selbst den freien.
shell("input keyevent 4"); tap("Profil wechseln"); tap("Einstellungen"); scroll_to("Anbieterzugänge"); tap("Anbieterzugänge"); unlock()
until("Zwei Zugänge", lambda: find("Zugang 2") and len([n for n in screen() if n.get("text", "").startswith("Frei")]) == 2)
shot("zugaenge-1"); assert not [n for n in screen() if "geheim" in n.get("text", "")]
busy("anna"); tap("Live-TV"); scroll_to("ZDF"); tap("ZDF")
until("Läuft über den freien Zugang", lambda: requests("/live/bert/") and playing())
finish("zugang")
busy("anna", "bert"); scroll_to("Das Erste"); tap("Das Erste")
until("Verständliche Meldung, wenn alle belegt sind", lambda: find("Alle Zugänge sind gerade belegt", False)); shot("zugaenge-2")
busy(); tap("Nochmal versuchen"); until("Danach geht es weiter", playing)
finish("belegt")
peer.close()

print("\n".join(crashes()))
assert not crashes(), "Abstürze im Protokoll"
endurance("app.meinplayer", "app.meinplayer.MainActivity")
all_good()
