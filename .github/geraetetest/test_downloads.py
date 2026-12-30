"""Die Probe mit Downloads und „Spielen“ auf einem echten Android: über die 4.0 installieren, laden, Netz weg, schauen, löschen, bauen. Aufruf wie test.py"""
import hashlib
from handgriffe import *

FILM = os.path.join(os.path.dirname(LOG), "movie.mkv"); SIZE = os.path.getsize(FILM)
SDK = int(shell("getprop ro.build.version.sdk"))
PLACE = "/sdcard/Android/data/app.meinplayer/files/downloads"

def open_app(): shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.meinplayer/.MainActivity")
def playing():
    s = shell("dumpsys media_session"); s = s[s.find("app.meinplayer"):] if "app.meinplayer" in s else ""
    return re.search(r"state=(PLAYING\(3\)|3)\b|state=PLAYING", s) is not None
def position():
    """Wo der Film steht, in Millisekunden."""
    s = shell("dumpsys media_session"); s = s[s.find("app.meinplayer"):]; m = re.search(r"[ ,{]position=(\d+)", s); return int(m[1]) if m else 0
def server(what): urllib.request.urlopen("http://127.0.0.1:18080/" + what).read()
def files(): return {p[-1]: int(p[4]) for p in (l.split() for l in shell(f"ls -l {PLACE}").splitlines()) if len(p) > 6}
def done(): return [n for n in files() if n.endswith(".mkv")]
def flight(on):
    shell(f"cmd connectivity airplane-mode {'enable' if on else 'disable'}")
    until("Netz weg" if on else "Netz wieder da", lambda: ("1 received" in shell("ping -c 1 -W 2 10.0.2.2")) != on, 60)
def tab(name):
    """Der Reiter: unten in der Leiste oder links am Rand, nie die Überschrift."""
    hits = until(f"Reiter „{name}“", lambda: [n for n in screen() if name in (n.get("text"), n.get("content-desc"))])
    tap_node(max(hits, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1])))
def allow():
    """Beim ersten Mal fragt Android, ob die App Mitteilungen zeigen darf."""
    tap_node(until("Frage nach Mitteilungen", lambda: next((n for n in screen() if n.get("resource-id", "").endswith("permission_allow_button")), None)))
def order(film, first=False):
    tab("Filme"); tap(film)
    tap_node(until("Knopf zum Laden", lambda: find("Film herunterladen") or find("Herunterladen")))
    # Kleine Filme lädt die App ohne Rückfrage, vor grossen nennt sie erst die Grösse.
    before = len(requests("/movie/"))
    if first and SDK >= 33: allow()
    until("Der Film kommt", lambda: len(requests("/movie/")) > before); shot(f"dl-1-{film.split()[-1]}")
def downloads():
    tab("Start"); scroll_to("Downloads"); tap("Downloads"); until("Bereich Downloads", lambda: find(" frei", False) or find("Noch nichts geladen"))

# So liegt die App heute auf den Geräten: 4.0, angemeldet
install_alt = adb("install", "-r", "Alt.apk"); print(install_alt)
shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
adb("logcat", "-G", "8M"); adb("logcat", "-c")
# Geladen wird nur im WLAN. Fehlt es dem Emulator noch, wartet die App zu Recht, und der Test sähe nie einen Film.
shell("svc wifi enable"); until("WLAN da", lambda: "TRANSPORT_WIFI" in shell("dumpsys connectivity | grep -E 'Transports: WIFI|TRANSPORT_WIFI|WIFI CONNECTED'") or "Transports: WIFI" in shell("dumpsys connectivity"), 90)
open_app(); until("Vorspann der 4.0 vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in()
until("4.0 angemeldet", lambda: find("Deine Startseite lernt dich kennen"), 60)
print(adb("install", "-r", APK)); open_app()
until("Nach dem Update noch angemeldet", lambda: find("Deine Startseite lernt dich kennen"), 60)
version = shell("dumpsys package app.meinplayer | grep versionName").strip(); print(version); assert "4.2 Probe" in version

# Laden, langsam wie zu Hause, und einmal reisst die Leitung
server(f"bremse?rate=400000&cut={SIZE // 3}")
order("Das Boot", first=True)
until("Android weiss davon", lambda: "app.meinplayer" in shell("dumpsys activity services app.meinplayer") and "ownload" in shell("dumpsys activity services app.meinplayer"))
print([l.strip() for l in shell("dumpsys activity services app.meinplayer").splitlines() if "ServiceRecord" in l])
time.sleep(4); shell("input keyevent 3"); print("Dabei liegt die App im Hintergrund")
until("Die Leitung ist gerissen", lambda: requests("Leitung gekappt"), 90)
until("Der Film ist ganz da", done, 180)
ranges = [l for l in requests("/movie/") if "bytes=" in l]; print(*ranges[-4:], sep="")
assert ranges, "Nach dem Riss hat die App von vorn angefangen"
name = done()[0]; adb("pull", f"{PLACE}/{name}", f"{OUT}/geladen.mkv")
same = [hashlib.sha256(open(f, "rb").read()).hexdigest() for f in (FILM, f"{OUT}/geladen.mkv")]; os.remove(f"{OUT}/geladen.mkv")
assert same[0] == same[1], "Die geladene Datei ist nicht dieselbe"; print(f"ok   Byte für Byte dieselbe Datei ({SIZE} Bytes)")
until("Danach ruht der Dienst", lambda: not [l for l in shell("dumpsys activity services app.meinplayer").splitlines() if "ServiceRecord" in l and "ownload" in l], 60)

# Zweiter Film: Solange hier jemand schaut, wartet er
open_app(); order("Lola rennt"); time.sleep(4)
tab("Live-TV"); tap("Das Erste"); time.sleep(2)
if not playing() and find("Live ansehen"): tap("Live ansehen")  # Aufgeklappt zeigt der erste Tipp nur das Programm
until("Sender läuft", playing)
until("Der Download macht Platz", lambda: requests("Film abgebrochen"))
time.sleep(8); held = files(); time.sleep(8); assert files() == held, "Es wird neben dem Schauen geladen"
assert playing(), "Der Sender läuft nicht weiter"
shell("input keyevent 4"); until("Kleines Bild", lambda: find("Kleines Bild", False) or find("Beenden")); tap("Beenden"); until("Wiedergabe zu Ende", lambda: not playing())
until("Danach lädt er fertig", lambda: len(done()) == 2, 180)
downloads(); time.sleep(1); shot("dl-2-liste")

# Unterwegs, ohne Netz
flight(True); before = len(open(LOG).readlines())
tap("Das Boot"); until("Spielt ohne Netz", playing); until("Mit Ton", sounding)
a = position(); time.sleep(10); until("Bild und Ton laufen weiter", lambda: playing() and sounding()); shot("dl-3-spielt")
shell("input keyevent 90"); time.sleep(4); until("Vorspulen geht", playing); print("Stand:", a, position())
shell("input keyevent 127"); until("Angehalten", lambda: not playing())
shell("input keyevent 4"); time.sleep(1)
if find("Beenden"): tap("Beenden")
time.sleep(1); shell("am force-stop app.meinplayer"); open_app()
until("Start ohne Netz bietet die Downloads an", lambda: find("Kein Internet"), 60); shot("dl-4-ohne-netz")
downloads(); tap("Lola rennt"); until("Auch der zweite spielt ohne Netz", lambda: playing() and sounding())
shell("input keyevent 127"); shell("input keyevent 4"); time.sleep(1)
if find("Beenden"): tap("Beenden")
flight(False)
print("Anfragen inzwischen:", *open(LOG).readlines()[before:][:5])

# Löschen
until("Zurück bei den Downloads", lambda: find("Das Boot löschen") or shell("input keyevent 4") and None)
tap("Das Boot löschen"); until("Zurückholen möglich", lambda: find("Rückgängig")); shot("dl-5-geloescht")
until("Der Platz ist wieder frei", lambda: len(done()) == 1, 60)

# „Spielen“ im Kinderprofil
def pin(digits):
    for d in digits: tap(d)
tab("Start"); tap("Profil wechseln"); tap("Profil hinzufügen")
tap_node(until("Namensfeld", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
shell("input text Mia"); until("Name getippt", lambda: find("Mia")); shell("input keyevent 111"); time.sleep(1)
# Die Tastatur des Fold geht nicht mit jeder Taste zu, und auf ihr lässt sich nicht wischen.
if "mInputShown=true" in shell("dumpsys input_method"): shell("input keyevent 4"); time.sleep(1)
scroll_to("Kind"); tap("Kind"); scroll_to("Weiter"); tap("Weiter")
until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
until("Freigaben mit Vorschlag", lambda: find("KiKA")); tap("Freigeben"); until("Freigaben gespeichert", lambda: not find("Freigaben") and find("Start"))
assert not find("Spielen"), "Erwachsene sehen die Spiele"
tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1); tap("Mia")
tab("Spielen"); until("Klotzhafen steht bereit", lambda: find("Klotzhafen", False)); shot("sp-1-seite")
assert not find("Lola rennt", False), "Das Kind sieht einen fremden Download"
tap("Klotzhafen", False)
until("Das Spiel ist offen", lambda: any("KlotzhafenActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)); time.sleep(5); shot("sp-2-offen")
tap("Los"); time.sleep(3)
w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("dumpsys window displays | grep -m1 -o 'cur=[0-9x]*'"))[-1])
for x in (0.4, 0.5, 0.6): shell(f"input tap {int(w * x)} {h // 2}"); time.sleep(1.5)
shot("sp-3-gebaut"); assert not crashes(), "\n".join(crashes())
shell("am force-stop app.meinplayer"); open_app(); tab("Spielen"); tap("Klotzhafen", False)
until("Das Spiel ist wieder offen", lambda: find("Los")); time.sleep(3); shot("sp-4-wieder")
def bricks(name):
    """Anteil kräftig roter Punkte in der Mitte des Bildes: die gebauten Klötze."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "crop=iw*0.5:ih*0.35:iw*0.25:ih*0.45,scale=160:90,format=rgb24", "-f", "rawvideo", "-"], capture_output=True).stdout
    return sum(r > 180 and g < 110 and b < 110 for r, g, b in zip(raw[::3], raw[1::3], raw[2::3])) * 3 / max(len(raw), 1)
print("Rot im Hafen, leer, gebaut, nach dem Neustart:", *[f"{bricks(n):.3f}" for n in ("sp-2-offen", "sp-3-gebaut", "sp-4-wieder")])
assert bricks("sp-4-wieder") > bricks("sp-2-offen") + 0.02, "Die Stadt ist nach dem Neustart weg"

assert not crashes(), "\n".join(crashes())
print("ALLES OK")
