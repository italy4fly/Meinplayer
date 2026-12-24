"""Bedient die fertige APK auf einem echten Android (Emulator) wie ein Mensch. Aufruf: test.py <apk> <Ausgabeordner> <Server-Log>"""
import base64, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT, LOG = sys.argv[1:4]
os.makedirs(OUT, exist_ok=True)

def adb(*a, check=False, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120, check=check)
    return r.stdout if raw else r.stdout.decode(errors="replace")

def shell(cmd): return adb("shell", cmd)

def screen():
    shell("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
    xml = adb("exec-out", "cat", "/sdcard/u.xml")
    return [n.attrib for n in ET.fromstring(xml).iter("node")] if xml.startswith("<?xml") else []

def find(text, exact=True):
    """Letzter Treffer, damit bei gleichem Wort der Reiter unten gewinnt und nicht die Überschrift."""
    for n in reversed(screen()):
        if any((v == text) if exact else (text in v) for v in (n.get("text"), n.get("content-desc"))): return n

def until(what, probe, secs=40):
    end = time.time() + secs
    while time.time() < end:
        r = probe()
        if r: print("ok  ", what, flush=True); return r
        # Der Startbildschirm langsamer Emulatoren meldet sich gern als "reagiert nicht" – unsere App darf das nicht.
        if find("Launcher isn't responding", False): tap_node(find("Wait") or find("Close app"))
        time.sleep(1)
    shot("fehler"); print("\n".join(sorted({n.get("text") or n.get("content-desc") for n in screen()} - {""})))
    raise SystemExit("FEHLT: " + what)

def tap_node(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")

def tap(text, exact=True): tap_node(until(f"„{text}“ zu sehen", lambda: find(text, exact)))

def open_app():
    """Wie ein Tipp auf das App-Symbol. Ohne -W, das bleibt auf Android 8 aus dem Bild-im-Bild heraus hängen."""
    shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.meinplayer/.MainActivity")

def scroll_to(text, exact=True):
    """Auf kleinen Bildschirmen liegt manches der Startseite unter dem Rand."""
    def probe():
        if find(text, exact): return True
        w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
        shell(f"input swipe {w // 2} {h * 7 // 10} {w // 2} {h * 4 // 10} 600")
    until(f"„{text}“ auf der Startseite", probe)

def shot(name):
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", raw=True))
    small = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "scale='if(gt(iw,ih),640,300)':-2", "-q:v", "8", "-f", "mjpeg", "-"], capture_output=True).stdout
    print(f"BILD {name} {base64.b64encode(small).decode()}", flush=True)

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

def crashes(): return [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if "app.meinplayer" in l]

def requests(part): return [l for l in open(LOG) if part in l]

shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed")
adb("logcat", "-c")
print(adb("install", "-r", APK))
open_app()

until("Anmeldung", lambda: find("Willkommen", False))
tap_node(next(n for n in screen() if n.get("class") == "android.widget.EditText"))
link = "http://10.0.2.2:18080/get.php?username=anna&password=geheim"
for _ in range(4):  # frisch gestartete Emulatoren verschlucken gelegentlich Tasten
    for i in range(0, len(link), 8):
        shell(f"input text '{link[i:i + 8]}'")
        time.sleep(0.3)
    if find(link): break
    shell("input keyevent 123; for i in $(seq 70); do echo 67; done | xargs input keyevent")
until("Link vollständig getippt", lambda: find(link))
shell("input keyevent 111")
shot("1-login")
tap("Anmelden")
until("Begrüßung auf der Startseite", lambda: find("Deine Startseite lernt dich kennen"))
shot("2-start")
scroll_to("Das Erste")
until("Programm", lambda: find("Tatort: Borowski"))

tap("Live-TV")
until("Senderliste", lambda: find("ZDF"))
assert not find("BBC", False), "Fremdsprachiger Sender sichtbar"
shot("3-live")
tap("Das Erste")
until("Sender läuft", playing)
until("Ton (MP2)", sound)
time.sleep(12)
assert playing(), "Wiedergabe ist stehen geblieben"
shot("4-player")

shell("input keyevent 3")
until("Bild im Bild", pinned)
time.sleep(2)
assert playing(), "Bild im Bild spielt nicht weiter"
shot("5-bild-im-bild")
open_app()
time.sleep(3)
shell("input keyevent 4")
until("Zurück beendet die Wiedergabe", lambda: not playing())

tap("RTL")
until("Ausweichen auf andere Qualität", lambda: playing() and requests("/21.ts") and requests("/20.ts"))
shell("input keyevent 4")

tap("Filme")
tap("Das Boot")
tap("Abspielen", False)
until("Film läuft", playing)
until("Ton (AC-3)", sound)
time.sleep(45)
assert playing(), "Film ist stehen geblieben"
shot("6-film")
shell("input keyevent 4")
until("Fortsetzen angeboten", lambda: find("Weiterschauen", False) or find("Fortsetzen", False))
shot("7-fortsetzen")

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
until("Freigaben gespeichert", lambda: find("Familie") or find("Weiterschauen"))
shell("input keyevent 4")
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

print("\n".join(crashes()))
assert not crashes(), "Abstürze im Protokoll"
print("ALLES OK")
