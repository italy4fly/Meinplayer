"""Handgriffe für Downloads und „Spielen“: laden, ohne Netz schauen, ein Kinderprofil anlegen, im Klotzhafen bauen."""
from handgriffe import *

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
def at_cards(there):
    """Beim wilden Tippen trifft nach dem Schliessen noch ein Tipp die Leiste: Dann liegt eine andere Seite vorn als „Spielen“."""
    if not there(): tab("Spielen"); until("Die Spiele liegen da", there)
def wifi(): return "Transports: WIFI" in shell("dumpsys connectivity") or "TRANSPORT_WIFI" in shell("dumpsys connectivity | grep -E 'TRANSPORT_WIFI|WIFI CONNECTED'")
def allow():
    """Beim ersten Mal fragt Android, ob die App Mitteilungen zeigen darf."""
    button = lambda: next((n for n in screen() if n.get("resource-id", "").endswith("permission_allow_button")), None)
    until("Frage nach Mitteilungen", button)
    # Das Fenster nimmt kurz nach dem Erscheinen noch keine Berührung an.
    def answered():
        n = button()
        if n is not None: time.sleep(1); tap_node(n)
        return n is None
    until("Mitteilungen erlaubt", answered)
def order(film, first=False):
    tab("Filme"); tap(film)
    tap_node(until("Knopf zum Laden", lambda: find("Film herunterladen") or find("Herunterladen")))
    # Kleine Filme lädt die App ohne Rückfrage, vor grossen nennt sie erst die Grösse.
    before = len(requests("/movie/"))
    if first and SDK >= 33: allow()
    came = lambda: len(requests("/movie/")) > before
    # Verliert der Emulator unterwegs sein WLAN, wartet die App zu Recht. Dann bekommt er es wieder.
    end = time.time() + 20
    while not came() and time.time() < end: time.sleep(1)
    if not came(): print("WLAN beim Warten:", wifi(), shell("dumpsys connectivity | grep -m3 -iE 'Active default network|NetworkAgentInfo'")[:900]); shell("svc wifi disable"); time.sleep(3); shell("svc wifi enable"); until("WLAN wieder da", wifi, 90)
    until("Der Film kommt", came, 60); shot(f"dl-1-{film.split()[-1]}")
def downloads():
    tab("Start"); scroll_to("Downloads"); tap("Downloads"); until("Bereich Downloads", lambda: find(" frei", False) or find("Noch nichts geladen"))
def prepare():
    shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    adb("logcat", "-G", "8M"); adb("logcat", "-c")
    # Geladen wird nur im WLAN. Fehlt es dem Emulator noch, wartet die App zu Recht, und der Test sähe nie einen Film.
    shell("svc wifi enable"); until("WLAN da", wifi, 90)
def version(): v = shell("dumpsys package app.meinplayer | grep versionName").strip(); print(v); return v
def signed_in(what): until(what, lambda: find("Deine Startseite lernt dich kennen"), 60)
def pin(digits):
    for d in digits: tap(d)
def child():
    """Mia bekommt ein Kinderprofil und steht danach auf ihrer Seite „Spielen“."""
    tab("Start"); tap("Profil wechseln"); tap("Profil hinzufügen")
    tap_node(until("Namensfeld", lambda: next((n for n in screen() if n.get("class") == "android.widget.EditText"), None)))
    # Ein Mensch tippt erst, wenn der Strich blinkt; der Test war manchmal schneller und verlor den ersten Buchstaben.
    until("Namensfeld bereit", lambda: any(n.get("class") == "android.widget.EditText" and n.get("focused") == "true" for n in screen())); time.sleep(1)
    shell("input text Mia"); until("Name getippt", lambda: find("Mia")); shell("input keyevent 111"); time.sleep(1)
    # Die Tastatur des Fold geht nicht mit jeder Taste zu, und auf ihr lässt sich nicht wischen.
    if "mInputShown=true" in shell("dumpsys input_method"): shell("input keyevent 4"); time.sleep(1)
    scroll_to("Kind"); tap("Kind"); scroll_to("Weiter"); tap("Weiter")
    until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
    until("Freigaben mit Vorschlag", lambda: find("KiKA")); tap("Freigeben"); until("Freigaben gespeichert", lambda: not find("Freigaben") and find("Start"))
    assert not find("Spielen"), "Erwachsene sehen die Spiele"
    tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1); tap("Mia")
    tab("Spielen"); until("Klotzhafen steht bereit", lambda: find("Klotzhafen", False)); shot("sp-1-seite")
def build():
    """Den Klotzhafen öffnen und drei Klötze setzen."""
    tap("Klotzhafen", False)
    until("Das Spiel ist offen", lambda: any("KlotzhafenActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)); time.sleep(5); shot("sp-2-offen")
    tap("Los"); time.sleep(3)
    w, h = map(int, re.findall(r"(\d+)x(\d+)", shell("dumpsys window displays | grep -m1 -o 'cur=[0-9x]*'"))[-1])
    for x in (0.4, 0.5, 0.6): shell(f"input tap {int(w * x)} {h // 2}"); time.sleep(1.5)
    shot("sp-3-gebaut"); assert not crashes(), "\n".join(crashes())
def return_to_harbour(name):
    shell("am force-stop app.meinplayer"); open_app(); tab("Spielen"); tap("Klotzhafen", False)
    until("Das Spiel ist wieder offen", lambda: find("Los")); time.sleep(3); shot(name)
def bricks(name):
    """Anteil kräftig roter Punkte in der Mitte des Bildes: die gebauten Klötze."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "crop=iw*0.5:ih*0.35:iw*0.25:ih*0.45,scale=160:90,format=rgb24", "-f", "rawvideo", "-"], capture_output=True).stdout
    return sum(r > 180 and g < 110 and b < 110 for r, g, b in zip(raw[::3], raw[1::3], raw[2::3])) * 3 / max(len(raw), 1)
