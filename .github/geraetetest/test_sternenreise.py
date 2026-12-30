"""Die Sternenreise in der wirklichen Webansicht eines Geräts: öffnen, eine Übung anfangen, antworten, hinausgehen. Aufruf wie test.py"""
from laden import *

# Die nachgebildete Grafik mancher Emulatoren stürzt mit der Webansicht ab. WEBANSICHT nimmt ihr hier die Grafikkarte weg, auf Geräten ändert das nichts.
if os.environ.get("WEBANSICHT"):
    adb("root"); time.sleep(3); adb("wait-for-device")
    shell(f"echo '_ {os.environ['WEBANSICHT']}' > /data/local/tmp/webview-command-line; chmod 644 /data/local/tmp/webview-command-line")
print(adb("install", "-r", APK)); prepare(); print("Webansicht:", shell("dumpsys package com.google.android.webview | grep -m1 versionName").strip())
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child()

# Sternenreise: eine Seite in der Webansicht des Geräts, ohne jede Verbindung
scroll_to("Sternenreise"); before = len(open(LOG).readlines()); tap("Sternenreise")
until("Die Sternenreise ist offen", lambda: any("SternenreiseActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l) and find("Zählen", False)); time.sleep(2); shot("st-1-start")
tap("Zählen", False); tap("Los geht's"); until("Die Aufgabe steht da", lambda: find("Aufgabe nochmal anhören") and find("Zurück zur Übersicht")); time.sleep(2); shot("st-2-aufgabe")
# Eine Antwort nach der anderen: Falsche werden blass, nach der richtigen geht es weiter.
seen = lambda: sorted(n.get("text") for n in screen() if (n.get("text") or "").isdigit() and n.get("clickable") == "true")
first = until("Antworten zum Antippen", seen); print("Antworten:", first)
for x in first:
    if find(x): tap(x); time.sleep(2)
shot("st-3-antwort")
tap("Zurück zur Übersicht"); until("Zurück bei den Übungen", lambda: find("Zählen", False)); tap("Fertig"); until("Zurück in der App", lambda: find("Spielen"))
print("Anfragen während der Sternenreise:", *open(LOG).readlines()[before:][:5]); assert not crashes(), "\n".join(crashes())


# Kurz in den Hintergrund: Die Seite bleibt, wo sie war
tap("Sternenreise"); until("Wieder offen", lambda: find("Plus", False)); shell("input keyevent 3"); time.sleep(3); open_app(); until("Immer noch da", lambda: find("Plus", False)); shot("st-4-zurueck")
assert not crashes(), "\n".join(crashes()); print("ALLES OK")
