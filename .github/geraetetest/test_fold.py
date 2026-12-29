"""Die Fold-Version auf einem faltbaren Android (Emulator): auf- und zuklappen, aufstellen, dabei weiterschauen. Aufruf: test_fold.py <apk> <Ausgabeordner> <Server-Log>"""
from handgriffe import *
import atexit

@atexit.register
def history():
    """Was Android mit der App gemacht hat: angehalten, wieder gestartet, abgestürzt?"""
    print("VERLAUF", *[l[6:] for l in adb("logcat", "-d", "-b", "events").splitlines() if re.search(r"wm_on_(start|stop|create|destroy|relaunch)\w*|wm_relaunch|power_screen|screen_toggled|device_state|am_crash|am_anr", l) and ("meinplayer" in l or "MainActivity" not in l and "wm_on" not in l)][-60:], sep="\n")
    print(adb("logcat", "-d", "-s", "ExoPlayerImplInternal", "MediaCodecRenderer", "MediaCodec", "CCodec", "ExoPlayerImpl", "DeviceStateManagerService", "DisplayManagerService", "PowerManagerService")[-5000:])

def open_app(): shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.meinplayer/.MainActivity")
def playing():
    s = shell("dumpsys media_session"); s = s[s.find("app.meinplayer"):] if "app.meinplayer" in s else ""
    return re.search(r"state=(PLAYING\(3\)|3)\b|state=PLAYING", s) is not None

def bend(angle): return adb("emu", "sensor", "set", "hinge-angle0", str(angle))
def width():
    """Breite des Fensters unserer App in dp."""
    m = re.findall(r"mCurrentConfig.*? w(\d+)dp|mLastReportedConfiguration.*? w(\d+)dp|CurrentConfiguration=\{.*? w(\d+)dp", shell("dumpsys activity activities"))
    return int(next(filter(None, m[0]))) if m else 0

def swing(start, end, seconds=1.2):
    """Von Hand klappen: viele kleine Schritte."""
    n = 24
    for i in range(n + 1): bend(start + (end - start) * i / n); time.sleep(seconds / n)

def rail(name):
    """Tippt auf die Leiste links. Dasselbe Wort steht oft auch als Überschrift da, aber immer weiter oben."""
    hits = until(f"„{name}“ in der Leiste", lambda: [n for n in screen() if name in (n.get("text"), n.get("content-desc"))])
    tap_node(max(hits, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1])))

def wake():
    """Zugeklappt sperrt Android den Bildschirm manchmal von selbst: wecken und hochwischen."""
    shell("input keyevent 224"); shell("wm dismiss-keyguard"); time.sleep(3)

def pid(): return shell("pidof app.meinplayer").strip()

print("Zustände:", shell("cmd device_state print-states"), "Scharnier:", adb("emu", "sensor", "get", "hinge-angle0"), shell("wm size"), shell("wm density"))
install(); bend(180); time.sleep(3)
if os.path.exists("MeinPlayer-3.1.apk"): update_from_old(open_app)
# Ohne Animationen lässt die App das Milchglas weg.
shell("settings put global animator_duration_scale 1")
open_app(); intro(); enter_link(); sign_in()
until("Begrüßung auf der Startseite", lambda: find("Deine Startseite lernt dich kennen")); shot("fold-1-start")
print("Fenster", width(), "dp"); assert width() >= 700, "Nicht aufgeklappt"
bar = until("Leiste", lambda: find("Live-TV")); x = int(re.findall(r"\d+", bar["bounds"])[2])
w = int(re.findall(r"(\d+)x", shell("wm size"))[-1]); assert x < w * 0.2, f"Leiste nicht an der Seite: {bar["bounds"]}"
rail("Live-TV"); until("Programm steht daneben", lambda: find("Live ansehen")); shot("fold-2-live")
rail("Filme"); tap("Das Boot"); until("Film neben der Liste", lambda: find("Abspielen", False) and find("Lola rennt")); shot("fold-3-film")
me = pid()

# Mitten in der Bewegung liegt das Milchglas darüber.
threading.Thread(target=lambda: swing(180, 120, 6)).start(); time.sleep(4); shot("fold-4-glas")
time.sleep(5); shot("fold-5-klar"); bend(180); time.sleep(2)

rail("Live-TV"); tap("Live ansehen"); until("Sender läuft", playing); time.sleep(6); shot("fold-6-player")
until("Sender unter dem Bild", lambda: find("ZDF"))
def states(secs):
    """Zustand des Players im Sekundentakt: 3 spielt, 6 wartet auf Daten."""
    end = time.time() + secs
    while time.time() < end: print("Zustand", *re.findall(r"state=([A-Z]+\(\d\)|\d), position=(\d+)", (t := shell("dumpsys media_session"))[t.find("app.meinplayer"):])[:1], flush=True); time.sleep(1)
threading.Thread(target=lambda: swing(180, 120, 6)).start(); states(4); shot("fold-7-glas-video"); states(4)
bend(180); time.sleep(3); assert playing() and len(requests("/live/")) == 1, "Beim halben Klappen darf der Sender nicht neu laden"

swing(180, 0); time.sleep(4)
wake()
if not width() < 600: print("Der Emulator hat den Bildschirm nicht gewechselt:", width(), shell("cmd device_state state"))
shot("fold-8-zu"); open_app(); until("Zugeklappt läuft der Sender", playing)
swing(0, 180); time.sleep(4); shot("fold-9-wieder-offen"); until("Wieder offen läuft der Sender", playing)
assert width() >= 700 and pid() == me, f"Die App hat neu angefangen: {me} -> {pid()}, {width()} dp"
for _ in range(12): swing(180, 0, 0.4); swing(0, 180, 0.4)
time.sleep(4); wake(); open_app(); until("Nach vielem Klappen läuft der Sender", playing); shot("fold-10-ende")
assert pid() == me and not crashes(), "\n".join(crashes()) or "Neustart"
print("Alles gut")
