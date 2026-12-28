"""Bedient die TV-App im Android-TV-Emulator nur mit Tasten, wie mit der Fernbedienung der Box."""
import re, time, urllib.parse, urllib.request
from handgriffe import *
from belastung import endurance

KEYS = dict(hoch=19, runter=20, links=21, rechts=22, ok=23, zurueck=4, programm_hoch=166, play=85)

def press(*names):
    for n in names: shell(f"input keyevent {KEYS[n]}"); time.sleep(0.35)

def label(nodes, n):
    """Text der gewählten Stelle samt allem, was darin liegt."""
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n["bounds"]))
    out = []
    for m in nodes:
        a, b, c, d = map(int, re.findall(r"\d+", m["bounds"]))
        if a >= x1 and b >= y1 and c <= x2 and d <= y2: out += [m.get("text", ""), m.get("content-desc", "")]
    return " ".join(t for t in out if t)

def focus():
    nodes = screen()
    f = [n for n in nodes if n.get("focused") == "true" and "ComposeView" not in n.get("class", "")]
    return label(nodes, f[-1]) if f else ""

def focus_on(text): until(f"Fokus auf „{text}“", lambda: text in focus())

def move(key, text):
    def probe():
        if text in focus(): return True
        press(key)
    until(f"mit {key} zu „{text}“", probe)

def number(kind): return len(requests(f"/{kind}/"))

install()
assert "app.meinplayer.tv" in shell("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER"), "fehlt auf dem TV-Startbildschirm"
shell("am start -W -n app.meinplayer.tv/app.meinplayer.tv.TvActivity")

# Anmelden wie vom Handy aus: Code ablesen, Nachricht des Anbieters einfügen
code = until("Code zum Anmelden", lambda: next((n["text"] for n in screen() if re.fullmatch(r"Code: \d{4}", n.get("text", ""))), None))[-4:]
shot("01-anmelden")
adb("forward", "tcp:8899", "tcp:8899")
assert "Fernseher anmelden" in urllib.request.urlopen(f"http://127.0.0.1:8899/?code={code}").read().decode()
form = urllib.parse.urlencode({"code": code, "text": "Benutzername: anna\nPasswort: geheim\nServer: http://10.0.2.2:18080"}).encode()
assert "Fertig" in urllib.request.urlopen("http://127.0.0.1:8899/", form, timeout=40).read().decode()

until("Startseite", lambda: find("Jetzt im Fernsehen"), 60)
focus_on("Das Erste")
until("Echtes Programm auf der Startseite, ohne den Anbieter", lambda: any(re.search(r"\d\d:\d\d – \d\d:\d\d", n.get("text")) for n in screen()), 90)
shot("02-start")

press("links"); move("runter", "Filme"); press("ok"); until("Filme", lambda: find("Alle Filme")); focus_on("Manitu")
# Filme durchblättern, so ungeduldig wie im echten Leben: Die Leiste darf nie von selbst über den Filmen aufgehen.
RAIL = {"Start", "Live-TV", "Filme", "Serien", "Suche", "Einstellungen", "Ich", ""}
def burst(*names): shell("input keyevent " + " ".join(str(KEYS[n]) for n in names))
def leftover():
    f = focus().strip()
    return f in RAIL or len(set(f.split())) == 1 and f.split()[0] in RAIL
def in_films(what):
    time.sleep(1.5)
    if leftover(): time.sleep(2)
    if leftover(): shot("fehler-leiste"); raise SystemExit(f"FEHLT: nach {what} steht der Fokus auf „{focus()}“ statt in den Filmen")
    print("ok  ", what, flush=True)

import os
bad=0; end=time.time()+780; n=0
while time.time()<end:
    way="runter" if n%8<5 else "hoch"
    burst(*[way]*15); time.sleep(.3); a=focus().strip(); time.sleep(1.2); b=focus().strip()
    if not a or not b:
        c=focus().strip(); print("AUSSETZER",n,repr(a),repr(b),repr(c),flush=True); shot(f"aus-{n}"); bad+=1
        if not c: time.sleep(3); print("  nach 3 s:",repr(focus()),flush=True); burst("runter"); time.sleep(1); print("  nach Taste:",repr(focus()),flush=True)
    if n%4==3: burst("ok"); time.sleep(.3*(n%5)); burst("zurueck"); time.sleep(1.2)
    if not find("Alle Filme"): shot(f"weg-{n}"); burst("zurueck"); time.sleep(1)
    if focus().strip() in RAIL: burst("rechts")
    n+=1
print("RUNDEN",n,"AUSSETZER",bad)
print(adb("logcat","-d","-s","MeinPlayer:W")[-6000:])
