"""Die Sternenreise in der wirklichen Webansicht eines Geräts: öffnen, eine Übung anfangen, antworten, hinausgehen. Aufruf wie test.py"""
import atexit
from laden import *

# Bricht etwas ab, steht hier, ob es die App war oder der Emulator
atexit.register(lambda: print("Abstürze:", adb("logcat", "-d", "-b", "crash")[-3000:] or "keine", flush=True))
print(adb("install", "-r", APK)); prepare(); print("Webansicht:", shell("dumpsys package com.google.android.webview | grep -m1 versionName").strip())
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()

# Sternenreise: eine Seite in der Webansicht des Geräts, ohne jede Verbindung
scroll_to("Sternenreise"); before = len(open(LOG).readlines()); tap("Sternenreise")
until("Die Sternenreise ist offen", lambda: any("SternenreiseActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l) and find("Zählen", False)); time.sleep(2); shot("st-1-start")
tap("Zählen", False); tap("Los geht's"); until("Die Aufgabe steht da", lambda: find("Aufgabe nochmal anhören") and find("Zurück zur Übersicht")); time.sleep(2); shot("st-2-aufgabe")
# Die Erzählerin ist der einzige Klang der App, den sie bei Android als Sprache anmeldet. Die Gerätestimme liefe unter einer fremden Nummer.
speaks = lambda: next((l.strip() for l in playbacks() if "CONTENT_TYPE_SPEECH" in l and "state:started" in l and any(f"u/pid:{u}/" in l for u in uids())), None)
def heard():
    n = find("Aufgabe nochmal anhören")
    if n is not None: tap_node(n)
    return next((l for _ in range(12) if (l := speaks()) or time.sleep(.3)), None)
print(until("Die Erzählerin spricht", heard)[:200], "| Nummern der App:", uids())
# Eine Antwort nach der anderen: Falsche werden blass, nach der richtigen geht es weiter.
seen = lambda: sorted(n.get("text") for n in screen() if (n.get("text") or "").isdigit() and n.get("clickable") == "true")
first = until("Antworten zum Antippen", seen); print("Antworten:", first)
for x in first:
    n = find(x)
    if n is not None: tap_node(n); time.sleep(2)
shot("st-3-antwort")
tap("Zurück zur Übersicht"); until("Zurück bei den Übungen", lambda: find("Zählen", False)); tap("Fertig"); until("Zurück in der App", lambda: find("Spielen"))
print("Anfragen während der Sternenreise:", *open(LOG).readlines()[before:][:5]); assert not crashes(), "\n".join(crashes())

# Mit der Home-Taste hinaus und über das Symbol zurück: Wie bei den anderen Spielen steht man wieder auf der Seite „Spielen“.
tap("Sternenreise"); until("Wieder offen", lambda: find("Plus", False)); shell("input keyevent 3"); time.sleep(3); open_app(); until("Zurück bei den Spielen", lambda: find("Sternenreise") and not find("Plus", False)); shot("st-4-zurueck")
assert not crashes(), "\n".join(crashes()); print("ALLES OK")
