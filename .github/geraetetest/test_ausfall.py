"""Der Anbieter ist neunzig Sekunden weg und kommt wieder: Der Film läuft von selbst weiter, an seiner Stelle und über eine einzige Verbindung. Aufruf wie test.py
Auf dem Emulator geht das nur mit der Wiedergabe am Handy; an den Fernseher zu schicken, prüfen die echten Geräte."""
from laden import *

print(adb("install", "-r", APK)); prepare(); assert VERSION in version()
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet")
def films(): return [l for l in requests('GET /movie/') if "OHNE ANTWORT" not in l]
def stopped():
    """Anhalten, damit Android die genaue Stelle erfährt."""
    shell("input keyevent 127"); until("Angehalten", lambda: not playing(), 15); return position() / 1000

def outage():
    # Gebremst gesendet, damit in keinem Zwischenspeicher der halbe Film liegt: Der Film braucht etwa 75 KB in der Sekunde.
    server("bremse?rate=150000"); tab("Filme"); tap("Das Boot"); tap("Abspielen", False); until("Der Film läuft", lambda: playing() and sounding(), 60); time.sleep(20)
    before = stopped(); shell("input keyevent 126"); until("Er läuft weiter", playing); sent = len(films()); off = time.time(); server("aus?90"); print(f"Anbieter aus bei {before:.0f} s", flush=True)
    dried = None
    while time.time() - off < 88:
        if dried is None and not playing(): dried = time.time() - off; shot("ausfall-1-wartet")
        time.sleep(2)
    print(f"Der Vorrat war nach {dried:.0f} s leer" if dried is not None else "Der Vorrat reichte die ganze Zeit", flush=True); shot("ausfall-2-vor-dem-ende")
    assert dried is not None, "Der Film stand nie still: So sagt diese Prüfung nichts über das Weiterlaufen"
    until("Der Anbieter ist wieder da, und der Film läuft ohne einen Tipp weiter", lambda: len(films()) > sent and playing() and sounding(), 90); shot("ausfall-3-wieder"); time.sleep(12)
    assert playing(), "Kaum wieder da, steht der Film erneut"
    after = stopped(); print(f"Stelle: vorher {before:.0f} s, jetzt {after:.0f} s"); assert after >= before + 15, f"Er lief nicht an seiner Stelle weiter: vorher {before:.0f} s, jetzt {after:.0f} s"
step("Neunzig Sekunden ohne Anbieter", outage)

def single():
    log = open(LOG).read(); lost = [l.split()[-1] for l in requests("OHNE ANTWORT")]; tried = lost.count("movie"); opened, closed = len(re.findall(r"STREAM AUF", log)), len(re.findall(r"STREAM ZU", log))
    print(f"{tried} Versuche nach dem Film, solange er weg war, und {len(lost) - tried} andere Fragen; Streams geöffnet {opened}, geschlossen {closed}"); print(*[l.strip() for l in log.splitlines() if "STREAM" in l or "ZWEI" in l or "ANBIETER" in l][-20:], sep="\n")
    assert "ANBIETER AUS" in log and opened >= 2, "Den Ausfall gab es gar nicht"
    assert "ZWEI VERBINDUNGEN" not in log, "Zwei Verbindungen zugleich: Der Zugang erlaubt nur eine"
    assert opened - closed <= 1, f"{opened - closed} Verbindungen sind noch offen"
    # Gerechnet sind es nach dem Code etwa 50 bis 58. Weit darüber hämmert die App auf den Anbieter ein.
    assert tried <= 90, f"{tried} Versuche nach dem Film in neunzig Sekunden sind zu viele"
step("Nur eine Verbindung", single)
server("bremse?rate=0"); all_good()
