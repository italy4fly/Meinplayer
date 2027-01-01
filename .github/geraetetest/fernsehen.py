"""Wege durch die App am Fernseher, nur mit den Tasten: Kinderprofil anlegen, Profil wählen, Einstellungen, koppeln."""
from tasten import *

PKG = "app.meinplayer.tv"
RAIL = ("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen")
def front(name): return any(name in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l)
def pin(digits):
    for d in digits: shell(f"input keyevent {7 + int(d)}"); time.sleep(0.4)
def on_rail(who):
    """In die Leiste, egal wo man steht. Ein Blick je Taste: Er dauert auf dem Emulator bis zu zwei Sekunden."""
    until("in der Leiste", lambda: (focus() or "?").startswith(RAIL + tuple(who)) or press("links"), 90)

def add_child():
    """Mia bekommt ein Kinderprofil mit PIN und schaut danach."""
    on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Hinzufügen"); press("ok")
    focus_on("OK zum Eintippen"); press("ok"); until("Tastatur", lambda: find("Leerzeichen")); shell("input text mia"); move("runter", "Fertig"); press("ok")
    until("Name steht da", lambda: "Name ändern" in focus()); move("runter", "Nur, was du freigibst"); press("ok"); move("runter", "Weiter"); press("ok")
    until("PIN festlegen", lambda: find("Eltern-PIN festlegen")); pin("2580"); until("PIN wiederholen", lambda: find("PIN wiederholen")); pin("2580")
    focus_on("Freigeben"); shot("2-freigaben"); press("ok"); until("Freigegeben", lambda: not find("Freigeben"))
    until("Zurück am Start", lambda: find("Jetzt im Fernsehen") or press("zurueck")); time.sleep(1)
    on_rail(("Ich",)); move("hoch", "Ich"); press("ok"); until("Wer schaut?", lambda: find("Wer schaut?")); move("rechts", "Mia"); press("ok")
    until("Mia schaut", lambda: not find("Wer schaut?")); time.sleep(2)
def cards(): on_rail(("Mia",)); move("runter", "Spielen"); press("ok"); focus_on("Klotzhafen")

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
def pair(peer):
    """Der Fernseher gibt den Code der Gegenstelle ein, und „Ich“ ist dort Stefan."""
    watch(*PARENTS); until("Startseite", lambda: find("Jetzt im Fernsehen") or find("Weiterschauen"), 60); settings("Geräte abgleichen"); press("ok"); focus_on("Code auf dem Fernseher zeigen"); walk("runter", "Code eingeben"); press("ok"); secret()
    code = peer.code(); until("Ziffern", lambda: find("Sechs Ziffern", False)); shell(f"input text {code}"); until("Code getippt", lambda: find(f"Eingabe: {code}", False) or find(code, False))
    move("runter", "Verbinden"); press("ok"); until("Frage, wer das ist", lambda: find("Wer ist „Ich“?")); focus_on("Stefan"); press("ok"); focus_on("Fertig"); press("ok"); focus_on("Jetzt abgleichen")
