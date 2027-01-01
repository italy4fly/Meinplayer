"""Die Fernbedienung auf dem Gerät: Kommt sie von selbst, sobald man es in die Hand nimmt? Einen Chromecast gibt es hier nicht."""
from handgriffe import *
from belastung import endurance

PKG = "app.meinplayer.fernbedienung"

def front(): return any(PKG in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def awake(): return "mWakefulness=Awake" in shell("dumpsys power")
def boot(): return shell("getprop sys.boot_completed").strip() == "1"

install()
shell(f"am start -n {PKG}/app.meinplayer.MainActivity")
intro()
enter_link()
shot("1-login")
sign_in()
until("Frage nach dem Fernseher", lambda: find("Welcher Fernseher?"))
until("Hinweis, wenn keiner gefunden wird", lambda: find("Kein Gerät gefunden", False))
shot("2-kein-fernseher")

# Einen Fernseher finden kann der Emulator nicht, also wird einer eingetragen.
adb("root"); time.sleep(3); adb("wait-for-device")
shell(f"am force-stop {PKG}")
path = f"/data/data/{PKG}/files/family.json"
family = shell(f"cat {path}")
assert family.startswith("{"), family
# Mit cat zurückschreiben, damit die Datei der App gehört.
adb("shell", f"""sed 's/^{{/{{"tv":{{"id":"test","name":"Wohnzimmer TV","host":"10.0.2.2"}},/' {path} > /data/local/tmp/f && cat /data/local/tmp/f > {path}""")
shell(f"am start -n {PKG}/app.meinplayer.MainActivity")

# Lautstärke und Ausschalten: gegen einen nachgebauten Samsung und ein nachgebautes Google TV (fernseher.py)
TV = os.path.dirname(LOG)
def tv(line): return lambda: any(line in l for l in open(f"{TV}/fernseher.log"))
def samsung():
    """Die erste Suche geht auf einem vollen Rechner manchmal ins Leere. Dann sucht man eben noch einmal, wie es dort steht."""
    n = find("Samsung Stube")
    if n is None and (again := find("Nochmal suchen")) is not None: tap_node(again); time.sleep(4)
    return n
until("Samsung im WLAN gefunden", samsung, 90)
shot("3-samsung")
tap("Über Wohnzimmer TV mit Code verbinden")
until("Google TV noch nicht erreichbar", lambda: find("Keine Antwort", False))
raw = adb("exec-out", "cat", f"/data/data/{PKG}/files/googletv.key", raw=True)
der = raw[4 + int.from_bytes(raw[:4], "big"):]
open(f"{TV}/neu", "w").write("-----BEGIN CERTIFICATE-----\n" + base64.encodebytes(der).decode() + "-----END CERTIFICATE-----\n")
os.rename(f"{TV}/neu", f"{TV}/app.crt")
until("Google TV bereit", tv("GOOGLE bereit"))
tap("Über Wohnzimmer TV mit Code verbinden")
until("Frage nach dem Code", lambda: find("Tippe den Code ein", False))
tap_node(next(n for n in screen() if n.get("class") == "android.widget.EditText"))
shell("input text " + [l.split()[-1] for l in open(f"{TV}/fernseher.log") if "Code" in l][-1])
shell("input keyevent 66")
until("Mit Google TV gekoppelt", lambda: find("Verbunden mit Wohnzimmer TV", False))
tap("Lauter")
until("Google TV wird lauter", tv("GOOGLE KEYCODE_VOLUME_UP"))
tap("Klappt nicht, anders verbinden")
tap("Samsung Stube")
until("Hinweis auf „Zulassen“", lambda: find("Zulassen", False))
until("Mit dem Samsung verbunden", lambda: find("Verbunden mit Samsung Stube", False))
shot("3-verbunden")
tap("Lauter")
until("Samsung wird lauter", tv("SAMSUNG KEY_VOLUP"))
tap("Klappt, fertig")
until("Angebot, von selbst zu starten", lambda: find("Immer gleich da"))
shot("3-automatisch")
tap("Als Startbildschirm festlegen")
until("Androids Rückfrage", lambda: any(PKG not in n.get("package", "") for n in screen()) and find("Fernbedienung"))
shot("4-rueckfrage")
tap("Fernbedienung")
time.sleep(1)
ok = find("Set as default") or find("Als Standard festlegen")
if ok: tap_node(ok)
until("Tasten", lambda: find("Bereit") and find("Einschalten"))
until("Ist jetzt der Startbildschirm", lambda: PKG in shell("cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME"))
time.sleep(2)
shot("5-tasten")

tap("Leiser")
until("Leiser auf den Tasten", tv("SAMSUNG KEY_VOLDOWN"))
tap("Stumm")
until("Stumm", tv("SAMSUNG KEY_MUTE"))
tap("Ein oder aus")
until("Ausschalten", tv("SAMSUNG KEY_POWER"))
assert tv("mit Schlüssel")(), "Der Samsung müsste jedes Mal neu gefragt haben"

tap("Filme")
until("Filme", lambda: find("Das Boot"))
shell("input keyevent 3")
until("Home-Taste führt zu den Tasten", lambda: front() and find("Einschalten"))
shell("input keyevent 4")
time.sleep(2)
assert front(), "Zurück verlässt die Fernbedienung"

shell("am start -a android.settings.SETTINGS")
until("Andere App vorn", lambda: not front())
shell("input keyevent 3")
until("Und mit Home wieder da", front)

# Die Seiten der Version 4.0. Ansehen und Suchen dürfen den Fernseher nie einschalten.
tap("Live-TV")
until("Senderliste mit Nummern", lambda: find("ZDF") and find("2") and find("ZDF einschalten"))
shot("5a-live")
tap("Programm von ZDF")
until("Seite des Senders, startet am Fernseher", lambda: find("Live ansehen") and find("auf Wohnzimmer TV"))
assert not find("Erinnern") and not find(" erinnern", False), "Die Fernbedienung erinnert nicht"
shot("5a-sender")
tap("Zurück"); until("Zurück in der Senderliste", lambda: find("ZDF einschalten"))
tap("Filme"); tap("Das Boot")
until("Seite des Films, startet am Fernseher", lambda: find("Abspielen") and find("auf Wohnzimmer TV"))
shot("5a-film")
scroll_to("Mehr wie dieser")
tap("Suche")
tap_node(until("Suchfeld", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
shell("input text tagesschau"); until("Sendungen in der Suche", lambda: find("Im Fernsehen"), 90)
shell("input keyevent 66"); time.sleep(2)
assert not find(" erinnern", False) and not find("Erinnerungen"), "Die Fernbedienung erinnert nicht"
shot("5a-suche")
assert not find("Verbinde mit", False) and not requests("/live/") and not requests("/movie/"), "Ansehen allein startet nichts"
shell("input keyevent 3")
until("Mit Home wieder bei den Tasten", lambda: front() and find("Einschalten"))

# Zuhause: hinüber zu Google Home (hier eine leere App mit demselben Namen) und auf jedem Weg wieder zurück.
def google(): return any("com.google.android.apps.chromecast.app" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
put_on(f"{TV}/google-home.apk")
tap("Zuhause")
until("Erklärung des Rückwegs", lambda: find("So kommst du zurück"))
time.sleep(1)
shot("5b-zuhause")
tap("Google Home öffnen")
until("Google Home offen", google)
shell("input keyevent 3")
until("Home-Taste führt zurück", lambda: front() and find("Einschalten"))
tap("Zuhause")
until("Google Home offen, diesmal sofort", google)
# Offen heißt noch nicht, dass das Fenster schon Tasten annimmt.
until("Google Home nimmt Tasten an", lambda: "com.google.android.apps.chromecast.app" in "".join(l for l in shell("dumpsys window").splitlines() if "mCurrentFocus" in l))
shell("input keyevent 4")
until("Zurück-Taste führt zurück", lambda: front() and find("Einschalten"))
tap("Zuhause")
until("Google Home wieder offen", google)
# Android erlaubt Apps kurz nach dem Verlassen mehr als später, darum erst abwarten.
time.sleep(20)
shell("input keyevent 223")
until("Bildschirm aus in Google Home", lambda: not awake())
time.sleep(3)
shell("input keyevent 224")
until("Nach dem Aufwecken ist die Fernbedienung da", lambda: awake() and front() and find("Einschalten"))

shell("input keyevent 223")
until("Bildschirm aus", lambda: not awake())
time.sleep(3)
shell("input keyevent 224")
until("Bildschirm an: sofort über der Sperre, ohne Wischen", lambda: awake() and front() and find("Einschalten"))
shot("6-aufgeweckt")

tap("2")
until("Vorschau beim Tippen einer Nummer, dann Verbindung zum Fernseher", lambda: find("Verbinde mit Wohnzimmer TV", False) or find("Google Cast", False) or find("nicht gefunden", False))
shot("7-verbinde")
until("Verständlicher Fehler ohne Fernseher", lambda: find("▶ versucht es nochmal"), 60)
shot("8-fehler")
assert not requests("/live/"), "Auf dem Gerät selbst darf nichts abgespielt werden"

# Profile abgleichen. Die Fernbedienung liegt immer zuhause: Sie muss auch mit dunklem Bildschirm antworten.
shell("input keyevent 3"); until("Tasten", lambda: find("Lauter"))
peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")
def devices():
    tap("Profil wechseln"); tap("Einstellungen"); scroll_to("Geräte abgleichen"); tap("Geräte abgleichen")
connect(PKG, peer, devices)

# Frisch geöffnet fragt sie genau einmal nach dem Akkubetrieb. „Nein“ gilt: Weitergeben muss sie trotzdem.
SERVICE = f"{PKG}/app.meinplayer.Vermittler"
def relays(): return "isForeground=true" in shell(f"dumpsys activity services {SERVICE}")
def reopen(): shell(f"am force-stop {PKG}"); time.sleep(1); shell(f"am start -n {PKG}/app.meinplayer.MainActivity")
reopen(); until("Frage nach dem Akkubetrieb", lambda: find("Auch im Akkubetrieb weitergeben?"), 60); shot("8a-akku")
tap("Nein"); until("Dienst zum Weitergeben läuft", relays)
reopen(); until("Tasten, ohne noch einmal zu fragen", lambda: find("Einschalten") and not find("Auch im Akkubetrieb weitergeben?"), 60)
until("Dienst läuft wieder", relays)
shell("input keyevent 223"); until("Bildschirm aus", lambda: not awake())
time.sleep(60)
reached(peer, "Antwortet nach einer Minute mit dunklem Bildschirm")

def asleep_saves():
    """Sie hat selbst keine Spiele, bewahrt aber die Stände der Familie auf: Was ein Gerät verliert, gibt sie ihm zurück, auch mit dunklem Bildschirm."""
    peer.ask("kind Mia", "FAVORITEN "); peer.spielbuch(); sha = peer.stand("Mia", "klotzhafen", harbour(7)); there = lambda: shell(f"sha256sum /data/data/{PKG}/files/spielbuch/{sha}.txt").startswith(sha)
    peer.call("Der Spielstand liegt auf der Fernbedienung", there, 120); assert not awake(), "Der Bildschirm ist angegangen"
    peer.spielbuch("leer")
    peer.call("Und kommt von dort unverändert zurück", lambda: peer.zeige("Mia", "klotzhafen").shas == [sha], 120); print(peer.zeige("Mia", "klotzhafen")); assert not awake(), "Der Bildschirm ist angegangen"; assert there(), "Auf der Fernbedienung ist er jetzt weg"
step("Spielstand hinein und wieder heraus, Bildschirm aus", asleep_saves)

REDIR = 18899
def greeted(wait=10):
    """Antwortet die App auf den ersten Gruss? Dafür braucht es keinen Schlüssel. Der Anruf kommt über das nachgebaute Netz des Emulators:
    „adb forward“ ginge innen herum, und dort sperrt Android im Tiefschlaf nichts. Dass die Verbindung zustande kommt, sagt noch nichts: Sie nimmt schon der Emulator selbst an."""
    try:
        with socket.create_connection(("127.0.0.1", REDIR), wait) as s:
            s.settimeout(wait); s.sendall(b"\0\x0bMeinPlayer1S" + os.urandom(16)); got = b""
            while len(got) < 16 and (d := s.recv(16 - len(got))): got += d
            return len(got) == 16
    except OSError: return False
def tries(wanted, secs):
    """Ruft an, bis das Gewünschte zweimal nacheinander eintritt: Ein einzelner Anruf kann auf einem langsamen Rechner an etwas anderem scheitern."""
    end, row = time.time() + secs, 0
    while row < 2:
        row = row + 1 if greeted() == wanted else 0
        if row < 2 and time.time() > end: return False
    return True
def doze(): return shell("dumpsys deviceidle get deep").strip() == "IDLE"
def fall_asleep():
    for _ in range(10):
        shell("dumpsys battery unplug; dumpsys deviceidle enable all"); said = shell("dumpsys deviceidle force-idle").strip()
        if doze(): return
        time.sleep(3)
    raise SystemExit(f"FEHLT: Android geht nicht in den Tiefschlaf: {said}")
AWAKE = "geraetetest"
def hold(on):
    """Ohne Ladekabel und ohne Dienst hält auch der Kern des Emulators an, und dort weckt ihn nichts mehr, nicht einmal adb. Ein echtes Gerät weckt das WLAN bei einem Anruf; das gibt es hier nicht.
    Darum bleibt der Kern wach. Am Tiefschlaf von Android und an seiner Netzsperre ändert das nichts, und genau um die geht es."""
    shell(f"echo {AWAKE} > /sys/power/wake_{'' if on else 'un'}lock"); held = AWAKE in shell("cat /sys/power/wake_lock").split()
    if held != on: raise SystemExit("FEHLT: Der Kern des Emulators lässt sich nicht wach halten" if on else "FEHLT: Der Kern des Emulators darf nicht mehr schlafen")
def deep_sleep():
    """Die Nacht ohne Ladekabel: Android nimmt allen Apps das Netz. Nur wegen ihres Dienstes muss die Fernbedienung weiter antworten, und die Gegenprobe ohne ihn zeigt, dass es wirklich an ihm liegt."""
    assert not awake() and relays(), "Der Dienst läuft nicht"
    print("Umleitung:", adb("emu", "redir", "add", f"tcp:{REDIR}:8898").strip())
    try:
        hold(True)
        # Ohne diese Probe wüsste man nachher nicht, ob Android sperrt oder ob der Weg ins Gerät gar nicht geht. Was nicht geprüft werden konnte, gilt nicht als bestanden.
        if not tries(True, 60): raise SystemExit("FEHLT: Tiefschlaf nicht geprüft, über das Netz des Emulators ist die App auch wach nicht zu erreichen\n" + shell("ip -4 -o addr; ip route"))
        fall_asleep(); time.sleep(20)  # Die Sperre kommt erst nach und nach.
        if not tries(True, 90): raise SystemExit("FEHLT: Antwort im Tiefschlaf\n" + shell(f"dumpsys activity services {SERVICE}")[:1500])
        assert doze() and not awake(), "Das Gerät ist zwischendurch aufgewacht, die Probe zählt nicht"
        assert relays(), "Der Dienst ist im Tiefschlaf beendet worden"
        print("ok   Antwortet im Tiefschlaf ohne Ladekabel", flush=True)
        print(shell(f"am stopservice -n {SERVICE}").strip())
        silent = tries(False, 90); slept = doze()
        # Zuerst wieder einschalten: Auch nach einer gescheiterten Gegenprobe brauchen ihn die nächsten Abschnitte.
        print(shell(f"am start-foreground-service -n {SERVICE}").strip())
        assert slept, "Das Gerät ist während der Gegenprobe aufgewacht, sie zählt nicht"
        assert silent, "Auch ohne den Dienst kommt im Tiefschlaf eine Antwort: Die Probe beweist nichts"
        print("ok   Gegenprobe: Ohne den Dienst kommt im Tiefschlaf keine Antwort", flush=True)
        if not tries(True, 90): raise SystemExit("FEHLT: Antwort, nachdem der Dienst wieder läuft")
        print("ok   Mit dem Dienst wieder erreichbar", flush=True)
    finally:
        shell("dumpsys deviceidle unforce; dumpsys battery reset"); adb("emu", "redir", "del", f"tcp:{REDIR}"); hold(False)
step("Tiefschlaf ohne Ladekabel", deep_sleep)
shell("input keyevent 224"); until("Wieder an", awake)
peer.close()

# Das Absturzprotokoll übersteht den Neustart nicht.
assert not crashes(), "\n".join(crashes())
print(adb("reboot"))
time.sleep(15); adb("wait-for-device")
until_boot = time.time() + 240
while not boot():
    assert time.time() < until_boot, "Gerät startet nicht"
    time.sleep(2)
until("Nach dem Einschalten des Geräts von selbst da", lambda: front() and find("Einschalten"), 120)
shot("9-neustart")
# Als Startbildschirm ist die App hier ohnehin vorn und startet den Dienst selbst. Was nach dem Einschalten ohne sie geschieht, prüft VermittlerTest.
until("Läuft nach dem Einschalten wieder", relays, 90)
# Beim Update liegt eine andere App darüber: Dann kann nur der Empfänger VermittlerStart den Dienst wieder starten.
shell("am start -a android.settings.SETTINGS"); until("Andere App vorn", lambda: not front())
put_on(APK)
until("Gibt nach einem Update von selbst weiter, ohne dass jemand die App öffnet", relays, 90)
assert not front(), "Die App ist selbst nach vorn gekommen, das belegt den Empfänger nicht"
shell("input keyevent 3"); until("Mit Home wieder da", lambda: front() and find("Einschalten"), 60)

print("\n".join(crashes()))
assert not crashes(), "Abstürze im Protokoll"
endurance(PKG, "app.meinplayer.MainActivity")
all_good()
