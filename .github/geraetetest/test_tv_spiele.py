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
    """In die Leiste, egal wo man steht. Ein Blick je Taste: Er dauert auf dem Emulator bis zu zwei Sekunden."""
    until("in der Leiste", lambda: (focus() or "?").startswith(RAIL + tuple(who)) or press("links"), 90)

print(adb("install", "-r", "Alt.apk"))
shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
adb("logcat", "-G", "8M"); adb("logcat", "-c")
start_tv(); sign_in_by_phone(); until("4.0 angemeldet", lambda: find("Jetzt im Fernsehen"), 60)
print(adb("install", "-r", APK)); start_tv(); until("Nach dem Update noch angemeldet", lambda: find("Jetzt im Fernsehen"), 60)
version = shell(f"dumpsys package {PKG} | grep versionName").strip(); print(version); assert VERSION in version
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

# ---- Spielstände und Spielzeit auf zwei Geräten. Die Gegenstelle (Peer.kt) ist das andere. Jeder Abschnitt fängt bei sich selbst an. ----

PARENTS = ("Ich", "Stefan")
def walk(key, text, secs=120): until(f"mit {key} zu „{text}“", lambda: text in focus() or press(key), secs)
ASKED = "Vier Ziffern"
def asked(): return any(ASKED in (n.get("text") or "") for n in legible())
def secret(must=False):
    """Die Eltern-PIN, falls gefragt wird. Zu erkennen ist die Abfrage an ihrer zweiten Zeile: Oben steht „Eltern-PIN“ oder „Eltern-PIN für Ich“, und „Eltern-PIN ändern“ steht auch in der Familie, wo niemand fragt."""
    time.sleep(1.5)
    if must: until("Eltern-PIN", asked)
    if asked(): pin("2580"); until("PIN angenommen", lambda: not asked())
def watch(*names, free=False):
    """Neu gestartet fragt der Fernseher, wer schaut, und vor den Eltern nach der PIN. Ist sie eingegeben, gilt sie fünf Minuten lang überall. @param free hier darf er sie nicht verlangen, siehe [no_lock]"""
    shell(f"am force-stop {PKG}"); start_tv(); until("Wer schaut?", lambda: find("Wer schaut?"), 60); time.sleep(2); press("links", "links", "links")
    until(f"{names[-1]} ist gewählt", lambda: any(n in focus() for n in names) or press("rechts")); press("ok"); time.sleep(1.5)
    assert not free or not asked(), "Vor den Eltern steht die PIN, obwohl der Schalter aus ist und sie zuletzt geschaut haben"
    secret(); until("Gewählt", lambda: not find("Wer schaut?")); time.sleep(2)
def no_lock():
    """„PIN vor Erwachsenen-Profilen“ aus und neu gestartet: Nur so steht man bei den Eltern, ohne eben die PIN eingegeben zu haben. Sonst liesse sich nicht prüfen, ob eine Seite selbst danach fragt."""
    on_rail(PARENTS); until("Auf dem eigenen Profil", lambda: any(n in focus() for n in PARENTS) or press("hoch")); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1)
    walk("runter", "Familie verwalten"); press("ok"); secret(); until("Familie", lambda: find("Familie") and not find("Wer schaut?")); walk("runter", "PIN vor Erwachsenen-Profilen"); press("ok"); time.sleep(2); shot("9-wahl-0-schalter"); watch(*PARENTS, free=True)
def settings(entry):
    on_rail(PARENTS); walk("runter", "Einstellungen"); press("ok"); until("In den Einstellungen", lambda: find("Inhalte aktualisieren") and not any((focus() or "?").startswith(r) for r in RAIL + PARENTS))
    # Die Seite weiss noch, wo man zuletzt stand: Der Eintrag liegt darunter oder darüber.
    way, last = ["runter"], [""]
    def probe():
        f = focus()
        if entry in f: return True
        if f == last[0]: way[0] = "hoch" if way[0] == "runter" else "runter"
        last[0] = f; press(way[0])
    until(f"Auf „{entry}“", probe, 180)
peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")

def paired():
    watch(*PARENTS); until("Startseite", lambda: find("Jetzt im Fernsehen"), 60); settings("Geräte abgleichen"); press("ok"); focus_on("Code auf dem Fernseher zeigen"); walk("runter", "Code eingeben"); press("ok"); secret()
    code = peer.code(); until("Ziffern", lambda: find("Sechs Ziffern", False)); shell(f"input text {code}"); until("Code getippt", lambda: find(f"Eingabe: {code}", False) or find(code, False))
    move("runter", "Verbinden"); press("ok"); until("Frage, wer das ist", lambda: find("Wer ist „Ich“?")); focus_on("Stefan"); press("ok"); focus_on("Fertig"); press("ok"); focus_on("Jetzt abgleichen")
    peer.call("Gegenstelle kennt den Fernseher und Mia", lambda: ":8898" in peer.last("GERAETE") and "Mia" in peer.last("FAVORITEN")); peer.spielbuch()
    peer.call("Der Hafen vom Fernseher ist drüben", lambda: len(peer.zeige("Mia", "klotzhafen").shas) == 1); z = peer.zeige("Mia", "klotzhafen"); print(z); assert z.open[0][1].startswith("Fernseher"), f"Unerwarteter Gerätename: {z}"
coupled = step("Gekoppelt, der Hafen vom Fernseher kommt drüben an", paired)

def chosen_by_remote():
    (mine,), other = peer.zeige("Mia", "klotzhafen").shas, peer.stand("Mia", "klotzhafen", harbour(9), apart=True)
    watch("Mia"); cards(); peer.call("Mia sieht, dass es noch einen Stand gibt", lambda: find("Vom Klotzhafen gibt es noch einen zweiten Stand. Sag es deinen Eltern.")); shot("9-wahl-1-kind")
    watch(*PARENTS); no_lock(); settings("Zwei Spielstände von Mia"); assert "Im Klotzhafen wurde auf zwei Geräten gespielt. Beide sind noch da." in focus(), f"Unter dem Eintrag steht: {focus()}"; shot("9-wahl-2-einstellungen")
    press("ok"); time.sleep(2); assert not find("Welcher Stand soll weitergehen?"), "Die Wahl steht ohne PIN da"; secret(must=True)
    until("Beide Stände stehen zur Wahl", lambda: find("Welcher Stand soll weitergehen?") and find("Von der Gegenstelle")); focus_on("Von der Gegenstelle"); assert "Vom Gegenstelle" in focus(), f"Auf der Karte steht: {focus()}"; shot("9-wahl-3-karten")
    press("ok"); until("Rückfrage", lambda: find("Mit dem Stand vom Gegenstelle weiterspielen?")); focus_on("Abbrechen"); shot("9-wahl-4-rueckfrage"); move("rechts", "Weiterspielen"); press("ok")
    until("Erledigt", lambda: find("Erledigt.", False)); focus_on("Fertig"); press("ok")
    kept = lambda now, aside: (z := peer.zeige("Mia", "klotzhafen")).shas == [now] and [s for s, *_ in z.aside] == [aside]
    peer.call("Drüben gilt dasselbe, der andere ist aufgehoben", lambda: kept(other, mine)); until("Der Fokus ist noch da", lambda: focus()); assert not find("Zwei Spielstände von Mia"), "Nach der Wahl steht die Frage noch da"
    settings("Aufgehobene Spielstände"); press("ok"); secret(); until("Der andere liegt dort", lambda: find("Klotzhafen für Mia")); focus_on("Vom Fernseher"); shot("9-wahl-5-aufgehoben")
    press("ok"); focus_on("Zurückholen"); press("ok"); until("Erledigt", lambda: find("Erledigt.", False)); focus_on("Fertig"); press("ok"); peer.call("Der eigene Stand ist zurück", lambda: kept(mine, other))
    watch("Mia"); cards(); press("ok"); until("Klotzhafen ist offen", lambda: front("KlotzhafenActivity")); time.sleep(5); press("ok"); time.sleep(3); shot("9-wahl-6-hafen")
    back = change("4-hafen-leer", "9-wahl-6-hafen"); print("Wieder da:", f"{back:.3f}"); assert back > 0.02, "Zurückgeholt, aber der Hafen ist leer"
if coupled: step("Getrennt gebaut, am Fernseher gewählt und zurückgeholt", chosen_by_remote)

def returned():
    watch("Mia"); cards(); press("ok"); until("Klotzhafen ist offen", lambda: front("KlotzhafenActivity")); time.sleep(5); press("ok"); time.sleep(3)
    record_return("Fernseher Klotzhafen", lambda: shell(f"am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -f 0x10200000 -n {PKG}/app.meinplayer.tv.TvActivity"))
step("Home und App-Symbol im Spiel (nur aufgezeichnet)", returned)

def ten_more():
    """Die Zeit ist um, weil woanders gespielt wurde. Die Eltern geben im Kinderprofil zehn Minuten, ohne es zu verlassen."""
    watch("Mia"); cards(); peer.zeit("Mia", "30"); peer.call("Mit den Minuten von drüben schläft der Hafen", lambda: find("Der Hafen schläft. Morgen geht es weiter.") and find("Für Eltern")); shot("10-zeit-1-um")
    walk("runter", "Für Eltern"); press("ok"); secret(must=True); until("Zehn Minuten angeboten", lambda: find("Spielzeit für Mia") and find("Abbrechen")); focus_on("Heute noch 10 Minuten"); shot("10-zeit-2-eltern"); press("ok")
    until("Der Hafen ist wieder wach", lambda: not find("Für Eltern") and not find("schläft", False) and find("Klotzhafen")); assert not find("Einstellungen"), "Nach der PIN steht das Kind im Profil der Eltern"; shot("10-zeit-3-wach")
    peer.call("Die zehn Minuten gelten auch drüben", lambda: "ZEHN true" in peer.last("SPIELBUCH Mia"))
    until("Der Fokus ist noch da", lambda: focus()); until("Auf dem Klotzhafen", lambda: "Klotzhafen" in focus() or press("hoch")); press("ok"); until("Mia kann spielen", lambda: front("KlotzhafenActivity") and find("Los")); shot("10-zeit-4-spielt")
if coupled: step("„Für Eltern“: zehn Minuten, wenn die Zeit um ist", ten_more)

peer.close(); all_good()
