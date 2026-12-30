"""Handgriffe am Fernseher: Tasten der Fernbedienung drücken und nachsehen, was gewählt ist."""
import re, time, urllib.parse, urllib.request
from handgriffe import *

KEYS = dict(hoch=19, runter=20, links=21, rechts=22, ok=23, zurueck=4, programm_hoch=166, play=85, loeschen=67)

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

def start_tv(): shell("am start -W -n app.meinplayer.tv/app.meinplayer.tv.TvActivity")

def sign_in_by_phone():
    """Anmelden wie vom Handy aus: Code ablesen, Nachricht des Anbieters einfügen."""
    code = until("Code zum Anmelden", lambda: next((n["text"] for n in screen() if re.fullmatch(r"Code: \d{4}", n.get("text", ""))), None))[-4:]
    shot("01-anmelden")
    adb("forward", "tcp:8899", "tcp:8899")
    assert "Fernseher anmelden" in urllib.request.urlopen(f"http://127.0.0.1:8899/?code={code}").read().decode()
    form = urllib.parse.urlencode({"code": code, "text": "Benutzername: anna\nPasswort: geheim\nServer: http://10.0.2.2:18080"}).encode()
    assert "Fertig" in urllib.request.urlopen("http://127.0.0.1:8899/", form, timeout=40).read().decode()
