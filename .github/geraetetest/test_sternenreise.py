"""Die Sternenreise in der wirklichen Webansicht eines Geräts: öffnen, eine Übung anfangen, antworten, hinausgehen. Aufruf wie test.py"""
import atexit
from laden import *

# Bricht etwas ab, steht hier, ob es die App war oder der Emulator
atexit.register(lambda: print("Abstürze:", adb("logcat", "-d", "-b", "crash")[-3000:] or "keine", flush=True))
print(adb("install", "-r", APK)); prepare(); print("Webansicht:", shell("dumpsys package com.google.android.webview | grep -m1 versionName").strip())
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()

EXERCISES = ("Buchstaben finden", "Womit fängt es an?", "Wörter lesen", "Wörter bauen", "Zählen", "Mehr oder weniger", "Plus", "Minus")
def unread():
    """Welche Übungen nicht zu lesen sind. Die Webansicht gibt ihren Inhalt nur nach und nach heraus, darum zählt immer ein ganzer Blick."""
    seen = [n.get("text") or n.get("content-desc") or "" for n in screen()]; return [e for e in EXERCISES if not any(e in t for t in seen)]
def journey(what):
    """Öffnet die Sternenreise, bis alle Übungen zu lesen sind. Auf Android 15 meldete die Webansicht einmal 40 Sekunden lang nur den Titel der Seite, obwohl das Bild alles zeigte: Genau dann, und nur einmal, wird sie neu geöffnet."""
    for attempt in range(2):
        tap("Sternenreise"); end = time.time() + 60; gone = EXERCISES
        while time.time() < end:
            if any("SternenreiseActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l) and not (gone := unread()): print("ok  ", what, flush=True); return
            time.sleep(1)
        shot(f"st-ungelesen-{attempt + 1}"); print("Nicht zu lesen:", *gone, sep="\n", flush=True)
        # Den Titel mit dem Namen schreibt die Seite erst selbst: Steht er da, läuft sie, und es fehlt nur, was sie meldet.
        if attempt or not find("s Sternenreise", False): break
        shell("input keyevent 3"); time.sleep(3); open_app(); scroll_to("Sternenreise")
    raise SystemExit("FEHLT: " + what)

# Sternenreise: eine Seite in der Webansicht des Geräts, ohne jede Verbindung
scroll_to("Sternenreise"); before = len(open(LOG).readlines()); journey("Die Sternenreise ist offen"); time.sleep(2); shot("st-1-start")
tap("Zählen", False); tap("Los geht's"); until("Die Aufgabe steht da", lambda: find("Aufgabe nochmal anhören") and find("Zurück zur Übersicht")); time.sleep(2); shot("st-2-aufgabe")
# Android führt ihren Abspieler immer als „idle“. Darum sagt es die App selbst; zum Nachlesen stehen die Tonspuren des Systems daneben.
told = lambda what: shell("logcat -d -s MeinPlayer:I").count(what)
def tracks():
    """Tonspuren unserer App, wie sie gerade gemischt werden."""
    ours = shell("pidof app.meinplayer app.meinplayer.fold").split()
    return [l.strip()[:200] for l in shell("dumpsys media.audio_flinger").splitlines() if re.search(r"\byes\b", l) and any(re.search(rf"\b{p}\b", l) for p in ours)]
before_ear = told("Erzählerin spricht"); heard_tracks = []
def heard():
    n = find("Aufgabe nochmal anhören")
    if n is not None: tap_node(n)
    for _ in range(8):
        heard_tracks.extend(tracks())
        if told("Erzählerin spricht") > before_ear: heard_tracks.extend(tracks()); return True
        time.sleep(.3)
try: until("Die Erzählerin spricht", heard)
finally: print("Tonspuren:", *heard_tracks[:4], "Abspieler:", *playbacks(), "Protokoll:", shell("logcat -d -s MeinPlayer:I")[-900:], sep="\n", flush=True)
assert not told("Erzählerin stumm"), "Eine Aufnahme liess sich nicht abspielen"
# Eine Antwort nach der anderen: Falsche werden blass, nach der richtigen geht es weiter.
seen = lambda: sorted(n.get("text") for n in screen() if (n.get("text") or "").isdigit() and n.get("clickable") == "true")
first = until("Antworten zum Antippen", seen); print("Antworten:", first)
for x in first:
    n = find(x)
    if n is not None: tap_node(n); time.sleep(2)
shot("st-3-antwort")
tap("Zurück zur Übersicht"); until("Zurück bei den Übungen", lambda: not unread(), 90); tap("Fertig"); until("Zurück in der App", lambda: find("Spielen"))
print("Anfragen während der Sternenreise:", *open(LOG).readlines()[before:][:5]); assert not crashes(), "\n".join(crashes())

# Mit der Home-Taste hinaus und über das Symbol zurück: Wie bei den anderen Spielen steht man wieder auf der Seite „Spielen“.
journey("Wieder offen"); shell("input keyevent 3"); time.sleep(3); open_app(); until("Zurück bei den Spielen", lambda: find("Sternenreise") and not find("Plus", False)); shot("st-4-zurueck")
assert not crashes(), "\n".join(crashes()); print("ALLES OK")
