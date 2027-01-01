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
print(adb("install", "-r", f"{TV}/google-home.apk"))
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

print("\n".join(crashes()))
assert not crashes(), "Abstürze im Protokoll"
endurance(PKG, "app.meinplayer.MainActivity")
all_good()
