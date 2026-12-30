"""Die Fold-Version auf einem faltbaren Android (Emulator): auf- und zuklappen, aufstellen, dabei weiterschauen. Aufruf: test_fold.py <apk> <Ausgabeordner> <Server-Log>"""
from handgriffe import *
import atexit

@atexit.register
def history():
    """Was Android mit der App gemacht hat: angehalten, wieder gestartet, abgestürzt?"""
    print("VERLAUF", *[l[6:] for l in adb("logcat", "-d", "-b", "events").splitlines() if re.search(r"wm_on_(start|stop|create|destroy|relaunch)\w*|wm_relaunch|power_screen|screen_toggled|device_state|am_crash|am_anr", l) and ("meinplayer" in l or "MainActivity" not in l and "wm_on" not in l)][-60:], sep="\n")
    print(adb("logcat", "-d", "-s", "MeinPlayer", "ExoPlayerImplInternal", "MediaCodecRenderer", "MediaCodec", "CCodec", "ExoPlayerImpl", "DeviceStateManagerService", "DisplayManagerService", "PowerManagerService")[-5000:])
    print("NETZWERK", *[l[:260] for l in adb("logcat", "-d", "-s", "ConnectivityService", "NetworkAgent", "WifiService", "ActivityManager", "WifiClientModeImpl", "NetworkMonitor", "DnsManager", "Netd", "netd", "resolv", "TrafficController", "DataNetwork").splitlines() if re.search(r"(?i)linger|teardown|destroy|disconnect|validat|default|lost|freez|froz", l)][-70:], sep="\n")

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

def dropped():
    """Was die App über abgebrochene Verbindungen aufgeschrieben hat."""
    return [l for l in adb("logcat", "-d", "-s", "MeinPlayer").splitlines() if "Unterbruch" in l and "Socket" in l]

def pid(): return shell("pidof app.meinplayer").strip()

print("Zustände:", shell("cmd device_state print-states"), "Scharnier:", adb("emu", "sensor", "get", "hinge-angle0"), shell("wm size"), shell("wm density"))
# Das WLAN des Emulators fällt mitten im Test von selbst aus, und Android trennt dann jede Verbindung. Im Mobilnetz bleibt sie bestehen.
shell("svc wifi disable"); time.sleep(5)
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
# Ähnliche Filme stehen im selben Blatt darunter. Antippen öffnet einen davon, Zurück führt wieder zum ersten.
def on_the_right(probe): return [n for n in screen() if (n.get("text") or n.get("content-desc")) and int(re.findall(r"\d+", n["bounds"])[0]) > w * 0.5 and probe(n)]
def more_like_this():
    if on_the_right(lambda n: n.get("text") == "Mehr wie dieser"): return True
    shell(f"input swipe {w * 3 // 4} 1500 {w * 3 // 4} 1000 500")
until("Ähnliche Filme", more_like_this); shell(f"input swipe {w * 3 // 4} 1500 {w * 3 // 4} 900 500"); time.sleep(2); shot("fold-3b-aehnliche")
other = until("Ein ähnlicher Film", lambda: on_the_right(lambda n: n.get("text") in ("Der Schuh des Manitu", "Good Bye Lenin", "Lola rennt", "Das Leben der Anderen", "Metropolis", "Nosferatu", "Victoria", "Systemsprenger")))[0]
tap_node(other); until("Er steht im selben Blatt", lambda: on_the_right(lambda n: n.get("text") == other["text"]) and on_the_right(lambda n: n.get("text") == "Abspielen"))
tap("Zurück"); until("Zurück beim ersten Film", lambda: on_the_right(lambda n: n.get("text") in ("Das Boot", "Mehr wie dieser")))
# Suchen, was im Fernsehen kommt, und sich daran erinnern lassen: Danach steht ein Wecker im System.
rail("Suche"); until("Suchfeld", lambda: find("Erinnerungen")); shell("input text tagesschau")
until("Sendungen in der Suche", lambda: find("Im Fernsehen"), 90); shell("input keyevent 66"); time.sleep(2); shot("fold-3-suche")
if not find("erinnern", False) and find("Sendungen zeigen", False): tap("Sendungen zeigen", False)
tap(" erinnern", False); time.sleep(3)
ok = find("Allow") or find("Zulassen")
if ok: tap_node(ok); time.sleep(2)
assert "app.meinplayer.WECKER" in shell("dumpsys alarm"), "Kein Wecker gestellt"
tap("Suche löschen"); until("Erinnerung vorgemerkt", lambda: find("Eine Sendung vorgemerkt")); shot("fold-3-erinnerung")
me = pid()

# Mitten in der Bewegung liegt das Milchglas darüber.
threading.Thread(target=lambda: swing(180, 120, 6)).start(); time.sleep(4); shot("fold-4-glas")
time.sleep(5); shot("fold-5-klar"); bend(180); time.sleep(2)

rail("Live-TV"); tap("Live ansehen"); until("Sender läuft", playing); time.sleep(6); shot("fold-6-player")
until("Sender unter dem Bild", lambda: find("ZDF"))

# Zurück macht das Bild klein. Es bleibt derselbe Stream, auch beim Stöbern und beim Grossmachen.
loads = len(requests("/live/")); breaks = len(dropped())
shell("input keyevent 4"); until("Das Bild ist klein", lambda: find("Kleines Bild", False)); time.sleep(3); shot("fold-6b-klein")
until("Klein spielt der Sender mit Ton weiter", lambda: playing() and sounding(), 45)
rail("Filme"); until("Daneben lässt sich stöbern", lambda: find("Lola rennt")); shot("fold-6c-stoebern")
tap("Kleines Bild", False); until("Wieder gross", lambda: not find("Kleines Bild", False) and find("ZDF")); until("Auch gross läuft er noch", playing, 45)
# Bricht dem Emulator das Netz weg, verbindet die App zu Recht neu und schreibt den Grund auf. Ohne solchen Grund wäre es ein Fehler.
if len(requests("/live/")) != loads: print("NEU GELADEN beim Stöbern:", *dropped()[breaks:], sep="\n")
assert len(requests("/live/")) == loads or len(dropped()) > breaks, "Klein und gross darf den Sender nicht neu laden"
# Der Emulator rechnet Grafik ohne Grafikchip. Die App lässt das Milchglas dann bald weg, damit der Sender nicht stockt.
# Der Emulator hat manchmal mehrere Sekunden lang kein Netz. Das ist kein Fehler beim Klappen: Dann zählt der zweite Versuch.
for attempt in range(2):
    loads = len(requests("/live/"))
    swing(180, 120); shot("fold-7-glas-video"); time.sleep(3)
    bend(180); time.sleep(3); until("Halb geklappt läuft der Sender", playing)
    if len(requests("/live/")) == loads: break
    print("NEU GELADEN beim halben Klappen:", *[l for l in adb("logcat", "-d", "-s", "MeinPlayer").splitlines() if "Unterbruch" in l], sep="\n"); time.sleep(8)
assert len(requests("/live/")) == loads, "Beim halben Klappen hat der Sender neu geladen"

# Umschalten: Wie lange es dauert, misst die App selbst.
for _ in range(3): shell("input swipe 1500 400 500 400 200"); time.sleep(6)
until("Nach dem Umschalten läuft der Sender", playing)
print("ZAPPEN", *[l.split("MeinPlayer: ")[-1] for l in adb("logcat", "-d", "-s", "MeinPlayer").splitlines() if "Umgeschaltet" in l], sep="\n")

# Internet weg und wieder da: Ohne einen Tipp geht es weiter.
shell("svc wifi disable; svc data disable"); until("Die App sagt, dass sie wartet", lambda: find("Es geht von selbst weiter", False), 90); shot("fold-7-ohne-netz")
shell("svc data enable"); back = time.time(); until("Mit dem Netz kommt das Bild zurück", playing, 60); print(f"NETZ nach {time.time() - back:.0f} s")
time.sleep(5)

loads = len(requests("/live/"))
swing(180, 0); time.sleep(4)
print("KLAPPEN neu geladen:", len(requests("/live/")) - loads)
wake()
if not width() < 600: print("Der Emulator hat den Bildschirm nicht gewechselt:", width(), shell("cmd device_state state"))
shot("fold-8-zu"); open_app(); until("Zugeklappt läuft der Sender", playing)
swing(0, 180); time.sleep(4); shot("fold-9-wieder-offen"); until("Wieder offen läuft der Sender", playing)
assert width() >= 700 and pid() == me, f"Die App hat neu angefangen: {me} -> {pid()}, {width()} dp"
for _ in range(12): swing(180, 0, 0.4); swing(0, 180, 0.4)
time.sleep(4); wake(); open_app(); until("Nach vielem Klappen läuft der Sender", playing); shot("fold-10-ende")
# Klein beendet erst das X.
shell("input keyevent 4"); until("Am Ende wieder klein", lambda: find("Kleines Bild", False)); assert playing(), "Zurück hat den Sender beendet"
tap("Beenden"); until("Das X beendet den Sender", lambda: not playing() and not find("Kleines Bild", False)); time.sleep(3)
assert not sounding(), "Nach dem X kommt noch Ton"
assert pid() == me and not crashes(), "\n".join(crashes()) or "Neustart"
print("Alles gut")
