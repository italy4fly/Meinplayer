"""„Spielen“ und die neue Suche am Fernseher, nur mit den Tasten der Fernbedienung: über die 4.0 installieren, Kinderprofil anlegen, bauen, neu starten, dazu die Würfelwelt mit Regal und Werkstatt. Aufruf wie test.py"""
from tasten import *

PKG = "app.meinplayer.tv"
RAIL = ("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen")
def front(name): return any(name in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def pin(digits):
    for d in digits: shell(f"input keyevent {7 + int(d)}"); time.sleep(0.4)
def picture(name):
    return subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}.png", "-vf", "scale=160:90,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
def change(a, b):
    """Anteil der Fläche zwischen Knöpfen und Regal, der sich deutlich unterscheidet."""
    x, y = picture(a)[160 * 25:160 * 65], picture(b)[160 * 25:160 * 65]
    return sum(abs(p - q) > 24 for p, q in zip(x, y)) / max(len(x), 1)
def on_rail(who):
    """In die Leiste, egal wo man steht."""
    until("in der Leiste", lambda: any((focus() or "?").startswith(r) for r in RAIL + who) or press("links"))

print(adb("install", "-r", "Alt.apk"))
shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
adb("logcat", "-G", "8M"); adb("logcat", "-c")
start_tv(); sign_in_by_phone(); until("4.0 angemeldet", lambda: find("Jetzt im Fernsehen"), 60)
print(adb("install", "-r", APK)); start_tv(); until("Nach dem Update noch angemeldet", lambda: find("Jetzt im Fernsehen"), 60)
version = shell(f"dumpsys package {PKG} | grep versionName").strip(); print(version); assert "4.6" in version
assert not find("Spielen"), "Erwachsene sehen die Spiele"; shot("1-start")

# Ein Kinderprofil anlegen
on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Hinzufügen"); press("ok")
focus_on("OK zum Eintippen"); press("ok"); until("Tastatur", lambda: find("Leerzeichen")); shell("input text mia"); move("runter", "Fertig"); press("ok")
until("Name steht da", lambda: "Name ändern" in focus()); move("runter", "Nur, was du freigibst"); press("ok"); move("runter", "Weiter"); press("ok")
until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
focus_on("Freigeben"); shot("2-freigaben"); press("ok"); until("Freigegeben", lambda: not find("Freigeben"))
until("Zurück am Start", lambda: find("Jetzt im Fernsehen") or press("zurueck")); time.sleep(1)
on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Mia"); press("ok")
until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)

# Spielen: Jedes Spiel öffnet sich und nimmt die Tasten an
def cards(): on_rail(("Mia",)); move("runter", "Spielen"); press("ok"); focus_on("Klotzhafen")
cards(); shot("3-spielen")
press("ok"); until("Klotzhafen ist offen", lambda: front("KlotzhafenActivity")); time.sleep(5); press("ok"); time.sleep(2); shot("4-hafen-leer")
for tile in range(4): press("runter", "rechts", "rechts", "ok", "ok", "rechts", "ok", "rechts", "ok")
time.sleep(3); shot("5-hafen-gebaut"); built = change("4-hafen-leer", "5-hafen-gebaut"); print("Gebaut:", f"{built:.3f}"); assert built > 0.02, "Es wurde nichts gebaut"
def again():
    shell(f"am force-stop {PKG}"); start_tv(); until("Wieder da", lambda: find("Wer schaut?") or find("Start"), 60); time.sleep(2)
    if find("Wer schaut?"): until("Mia gewählt", lambda: "Mia" in focus() or press("rechts")); press("ok"); until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)
    assert not find("Einstellungen"), "Nach dem Neustart steht das Kind im Profil der Eltern"
    cards()
again(); press("ok"); until("Klotzhafen ist wieder offen", lambda: front("KlotzhafenActivity")); time.sleep(5); press("ok"); time.sleep(3); shot("6-hafen-wieder")
kept = change("4-hafen-leer", "6-hafen-wieder"); print("Noch da:", f"{kept:.3f}"); assert kept > 0.02, "Die Stadt ist nach dem Neustart weg"
for name, title in (("HeldenkinoActivity", "Heldenkino"), ("InselretterActivity", "Inselretter")):
    again(); move("rechts", title); press("ok"); until(f"{title} ist offen", lambda: front(name)); time.sleep(5); shot(f"7-{title}-1")
    press("ok"); time.sleep(3); press("rechts", "ok"); time.sleep(3); shot(f"7-{title}-2"); assert front(name), f"{title} hat sich geschlossen"
    assert change(f"7-{title}-1", f"7-{title}-2") > 0.02, f"{title} nimmt die Tasten nicht an"
# Würfelwelt: Hier zählt, was im Regal steht. Jeder gesetzte Würfel fehlt dort danach, jeder ausgegrabene kommt dazu.
def shelf(name):
    """Eine Kachel im Regal: wie viele noch da sind, und ob sie in der Hand liegt."""
    nodes = screen(); n = next((n for n in nodes if n.get("content-desc") == name), None)
    if n is None: return None, False
    count = re.search(r"\d+", label(nodes, n)); return int(count[0]) if count else None, chosen(nodes, n)
def wait(n): steps(n, PKG)
def cubes(): again(); move("rechts", "Würfelwelt"); press("ok"); until("Würfelwelt ist offen", lambda: front("WuerfelweltActivity") and find("Los")); time.sleep(4)
RED, PLANK = "Ein roter Würfel", "Glatte Bretter"
cubes(); shot("8-welt-1-hallo"); press("ok"); until("Zehn rote liegen bereit", lambda: shelf(RED) == (10, True)); wait(30); shot("8-welt-2-anfang")
# Eine neue Seite nimmt OK erst nach 15 Schritten an, und Mumpel kommt 200 nach der letzten Stufe: Gewartet wird in Schritten des Spiels.
for n in (9, 8, 7): press("ok"); until(f"Noch {n} rote", lambda: shelf(RED)[0] == n)
until("Mumpel bringt die Schaufel", lambda: shelf("Schaufel")[1], 120); wait(60); shot("8-welt-3-mumpel")
press("ok"); wait(30); shot("8-welt-4-funkelstein")
press("zurueck", "rechts", "rechts"); until("Im Regal liegt der rote in der Hand", lambda: shelf(RED) == (7, True)); press("ok")
for i in range(4): press(*["rechts"][:i], "ok"); until(f"Noch {6 - i} rote", lambda: shelf(RED)[0] == 6 - i)
wait(30); shot("8-welt-5-gebaut")
press("zurueck", "links", "links"); until("Die Schaufel liegt in der Hand", lambda: shelf("Schaufel")[1]); press("ok", "ok"); until("Einen Würfel ausgegraben", lambda: shelf(RED)[0] == 4)
# Vom Regal hinauf zu den Knöpfen und hinüber zur Werkstatt: Aus einem Stamm werden Bretter.
press("zurueck", "hoch", "rechts", "ok"); until("Die Werkstatt ist offen", lambda: find("Säge")); wait(30); press("rechts", "rechts", "rechts", "ok"); until("Der Stamm ist gewählt", lambda: shelf("Ein Stück Baumstamm")[1])
press("hoch", "links", "ok"); wait(120); shot("8-welt-6-werkstatt"); press("zurueck"); until("Fünf Bretter liegen im Regal", lambda: shelf(PLANK) == (5, True))
wait(30); press("ok", "rechts", "ok"); until("Zwei Bretter gesetzt", lambda: shelf(PLANK)[0] == 3); wait(30); shot("8-welt-7-bretter")
# Hinaus geht es über das Menü und die Nacht.
press("zurueck", "zurueck"); until("Das Menü ist offen", lambda: find("Fertig")); wait(30); press("rechts", "rechts", "rechts", "rechts", "ok"); until("Gute Nacht", lambda: find("Tschüss")); wait(120); shot("8-welt-8-nacht")
# Verabschiedet wird erst 90 Schritte nach dem Gute Nacht, und nur einmal: Ein zweites OK öffnete die Karte dahinter.
press("ok"); until("Zurück bei den Spielen", lambda: front("TvActivity"))
cubes(); press("ok"); until("Nach dem Neustart liegt alles noch da", lambda: shelf(PLANK) == (3, True)); wait(60); shot("8-welt-9-wieder"); print("Unterschied nach dem Neustart:", f"{change('8-welt-7-bretter', '8-welt-9-wieder'):.3f}")
# Rückgängig kennt das Spiel nach einem Neustart nur, wenn auch die gespeicherte Insel dazu passt.
press("zurueck", "hoch", "hoch", "ok"); until("Rückgängig holt ein Brett zurück", lambda: shelf(PLANK)[0] == 4); shot("8-welt-10-zurueck")
assert not crashes(), "\n".join(crashes())
print("ALLES OK")
