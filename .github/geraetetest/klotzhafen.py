"""Klotzhafen auf einem simulierten Tablet und Fernseher: bauen, weglegen, beenden, weiterbauen. Aufruf: klotzhafen.py APK ORDNER tablet|tv"""
import base64, os, re, subprocess, sys, time

APK, OUT, KIND = sys.argv[1:4]
PKG = "app.meinplayer.klotzhafen"
os.makedirs(OUT, exist_ok=True)

def adb(*a, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=400)
    return r.stdout if raw else r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")
def shell(c): return adb("shell", c)
def shot(name):
    file = f"{OUT}/{KIND}-{name}.png"
    open(file, "wb").write(adb("exec-out", "screencap", "-p", raw=True))
    small = subprocess.run(["ffmpeg", "-v", "error", "-i", file, "-vf", "scale=800:-2", "-q:v", "8", "-f", "mjpeg", "-"], capture_output=True).stdout
    print(f"BILD {KIND}-{name} {base64.b64encode(small).decode()}", flush=True)
def picture(name):
    """Klein und grau: So lassen sich zwei Bilder vergleichen."""
    return subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{KIND}-{name}.png", "-vf", "scale=160:90,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
def change(a, b):
    """Anteil der Fläche zwischen Knöpfen und Regal, der sich deutlich unterscheidet."""
    x, y = picture(a)[160 * 25:160 * 65], picture(b)[160 * 25:160 * 65]
    return sum(abs(p - q) > 24 for p, q in zip(x, y)) / len(x)
def until(what, check, seconds=40):
    end = time.time() + seconds
    while time.time() < end:
        if check(): print("ok  ", what); return
        time.sleep(0.5)
    shot("fehlt"); print("FEHLT:", what); print("STADT", town(), shell(f"ls -la /data/data/{PKG}/files"), shell("id")); print(adb("logcat", "-d", "-b", "crash")[-4000:]); sys.exit(1)

def front(): return any(PKG in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def pid(): return shell(f"pidof {PKG}").strip()
def town():
    """Die gespeicherte Stadt; leer, solange nichts gebaut ist."""
    t = shell(f"cat /data/data/{PKG}/files/stadt.txt")
    return t if t.startswith("klotzhafen") else ""
def start(): shell(f"am start -n {PKG}/.MainActivity"); until("Klotzhafen offen", front); time.sleep(4)
def frames():
    s = shell(f"dumpsys gfxinfo {PKG}")
    return {k: re.search(k + r": *(.*)", s).group(1) for k in ("Total frames rendered", "Janky frames", "50th percentile", "90th percentile", "99th percentile") if re.search(k + r": *(.*)", s)}

print(adb("root")); time.sleep(3); adb("wait-for-device")
if KIND == "tablet":
    # Masse wie beim Tablet im Kinderzimmer: 1280 x 800 Punkte, 8 Zoll
    shell("wm size 800x1280"); shell("wm density 213"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); time.sleep(3)
# Der Startbildschirm langsamer Emulatoren meldet sich gern als „reagiert nicht“ und läge dann über dem Spiel. Abstürze unserer App stehen im Protokoll.
shell("settings put global hide_error_dialogs 1"); shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
put = subprocess.run(["adb", "install", "-r", APK], capture_output=True, text=True, timeout=400); print(put.stdout, put.stderr)
if "Success" not in put.stdout: raise SystemExit("FEHLT: Der Klotzhafen liess sich nicht installieren")
adb("logcat", "-c")
start(); shot("1-hallo")
W, H = (1280, 800) if KIND == "tablet" else (1920, 1080)

def tap(x, y): shell(f"input tap {int(x * W)} {int(y * H)}"); time.sleep(0.7)
def key(*k):
    for c in k: shell(f"input keyevent {c}"); time.sleep(0.35)
LEFT, RIGHT, UP, DOWN, OK, BACK = 21, 22, 19, 20, 23, 4

if KIND == "tablet": tap(0.5, 0.34)
else: key(OK)
time.sleep(2); shot("2-leer")
before = town()
if KIND == "tablet":
    # Haus, Fenster, Dach, Brücke, Baum: jeweils im Regal wählen und auf den Hafen tippen
    for tile, xs in ((1, (0.25, 0.32, 0.45)), (3, (0.25, 0.32, 0.45)), (4, (0.25, 0.32, 0.45)), (6, (0.7,)), (7, (0.55,)), (8, (0.38,)), (10, (0.1,))):
        tap((tile + 0.54) / 12, 0.92)
        for x in xs: tap(x, 0.5)
else:
    for tile in (1, 3, 4, 7, 10):
        key(DOWN); [key(RIGHT) for _ in range(2)]; key(OK); time.sleep(1)  # Ein schnelles zweites OK nach der Wahl zählt nicht
        key(OK, RIGHT, OK, RIGHT, OK)
time.sleep(3); shot("3-gebaut")
built = change("2-leer", "3-gebaut"); print("GEBAUT", built); assert built > 0.03, "Es wurde nichts gebaut"
# Android TV lässt im Simulator niemanden an die Dateien der App; dort zählt der Bildvergleich weiter unten.
rooted = "root" in shell("id")
if rooted: until("Gebautes ist gespeichert", lambda: len(town()) > len(before))

# Kiro läuft: Dabei messen, wie flüssig gezeichnet wird. Der Emulator zeichnet ohne Grafikchip, die Zahlen sind darum nur ein Hinweis.
shell(f"dumpsys gfxinfo {PKG} reset")
if KIND == "tablet": tap(0.95, 0.07)
else: key(UP, RIGHT, RIGHT, RIGHT, OK)
time.sleep(3); shot("4-kiro"); time.sleep(7); shot("5-kiro")
print("BILDER", frames())
print("SPEICHER", re.findall(r"TOTAL PSS: *(\d+)", shell(f"dumpsys meminfo {PKG}")), "KB")

# Weggelegt darf nichts weiterlaufen.
shell("input keyevent 3"); until("Weggelegt", lambda: not front()); time.sleep(3)
def ticks(): return sum(map(int, shell(f"cat /proc/{pid()}/stat").rsplit(")", 1)[1].split()[11:13]))
a = ticks(); time.sleep(10); b = ticks(); print("RUHE", b - a, "Hundertstel in 10 s")
assert b - a < 30, "Unsichtbar arbeitet das Spiel weiter"

# Abgeschossen und wieder geöffnet: Die Stadt steht noch.
saved = town(); shell(f"am force-stop {PKG}"); time.sleep(1); start(); shot("6-wieder-da")
# Die letzte Zeile ist die Stadt von jetzt, davor stehen die Stände für den Rückgängig-Pfeil.
assert not rooted or town().split("\n")[-1] == saved.split("\n")[-1], "Die Stadt hat sich verändert"

# Der Simulator zeichnet ohne Grafikchip, jede Taste wartet dort auf ihr Bild; am Fernseher genügen darum 600.
# Wildes Drücken: nichts stürzt ab, Zurück wirft nie einfach hinaus.
if KIND == "tablet": tap(0.5, 0.34)
else: key(OK)
time.sleep(2); shot("6-weiter")
again = change("3-gebaut", "6-weiter"); print("WIEDER DA", again); assert again < built / 2, "Die Stadt ist nach dem Neustart nicht dieselbe"
print("ok   Die Stadt steht noch")
# Zurück beim Bauen öffnet das Menü, noch einmal zurück baut man weiter.
shell("input keyevent 4"); time.sleep(2); shot("6-menue"); menu = change("6-weiter", "6-menue"); print("MENÜ", menu); assert front() and menu > 0.1, "Zurück öffnet kein Menü"
shell("input keyevent 4"); time.sleep(2); assert front(), "Zurück im Menü wirft aus dem Spiel"
if KIND == "tablet": print(shell(f"monkey -p {PKG} --pct-touch 80 --pct-motion 20 --throttle 40 -v -s 7 1500")[-160:])
else: print(shell(f"monkey -p {PKG} --pct-nav 60 --pct-majornav 40 --throttle 40 -v -s 7 600")[-160:])
time.sleep(2); shot("7-wild")
crash = adb("logcat", "-d", "-b", "crash")
assert PKG not in crash, crash[-4000:]
assert "ANR in " + PKG not in adb("logcat", "-d"), "Das Spiel hing"
# Wild gewischt geht am Tablet auch die Leiste des Systems auf, samt ihren Fenstern. Die nähmen sonst die Zurück-Taste an.
shell("cmd statusbar collapse; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS"); time.sleep(2)
if not front(): start()
shell("input keyevent 4"); time.sleep(2); shot("8-zurueck")
print("BILDER am Ende", frames())
print("Alles gut")
