"""Die Fernbedienung auf dem Gerät: Kommt sie von selbst, sobald man es in die Hand nimmt? Einen Chromecast gibt es hier nicht."""
from handgriffe import *

PKG = "app.meinplayer.fernbedienung"

def front(): return any(PKG in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def awake(): return "mWakefulness=Awake" in shell("dumpsys power")
def boot(): return shell("getprop sys.boot_completed").strip() == "1"

install()
shell(f"am start -n {PKG}/app.meinplayer.MainActivity")
enter_link()
shot("1-login")
tap("Anmelden")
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
adb("shell", f"""sed 's/^{{/{{"tv":{{"id":"test","name":"Wohnzimmer TV"}},/' {path} > /data/local/tmp/f && cat /data/local/tmp/f > {path}""")
shell(f"am start -n {PKG}/app.meinplayer.MainActivity")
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
print("ALLES OK")
