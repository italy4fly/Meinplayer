"""Downloads und „Spielen“ auf einem echten Android: über die 4.0 installieren, laden, Netz weg, schauen, löschen, bauen. Aufruf wie test.py"""
import hashlib
from laden import *

FILM = os.path.join(os.path.dirname(LOG), "movie.mkv"); SIZE = os.path.getsize(FILM)

# So liegt die App heute auf den Geräten: 4.0, angemeldet
print(adb("install", "-r", "Alt.apk")); prepare()
open_app(); until("Vorspann der 4.0 vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.0 angemeldet")
print(adb("install", "-r", APK)); open_app(); signed_in("Nach dem Update noch angemeldet"); assert "4.5" in version()

# Laden, langsam wie zu Hause, und einmal reisst die Leitung
server(f"bremse?rate=400000&cut={SIZE // 3}")
order("Das Boot", first=True)
until("Android weiss davon", lambda: "app.meinplayer" in shell("dumpsys activity services app.meinplayer") and "ownload" in shell("dumpsys activity services app.meinplayer"))
print([l.strip() for l in shell("dumpsys activity services app.meinplayer").splitlines() if "ServiceRecord" in l])
time.sleep(4); shell("input keyevent 3"); print("Dabei liegt die App im Hintergrund")
until("Die Leitung ist gerissen", lambda: requests("Leitung gekappt"), 90)
until("Der Film ist ganz da", done, 180)
ranges = [l for l in requests("/movie/") if "bytes=" in l]; print(*ranges[-4:], sep="")
assert ranges, "Nach dem Riss hat die App von vorn angefangen"
name = done()[0]; adb("pull", f"{PLACE}/{name}", f"{OUT}/geladen.mkv")
same = [hashlib.sha256(open(f, "rb").read()).hexdigest() for f in (FILM, f"{OUT}/geladen.mkv")]; os.remove(f"{OUT}/geladen.mkv")
assert same[0] == same[1], "Die geladene Datei ist nicht dieselbe"; print(f"ok   Byte für Byte dieselbe Datei ({SIZE} Bytes)")
until("Danach ruht der Dienst", lambda: not [l for l in shell("dumpsys activity services app.meinplayer").splitlines() if "ServiceRecord" in l and "ownload" in l], 60)

# Zweiter Film: Solange hier jemand schaut, wartet er
open_app(); order("Lola rennt"); time.sleep(4)
tab("Live-TV"); tap("Das Erste"); time.sleep(2)
if not playing() and find("Live ansehen"): tap("Live ansehen")  # Aufgeklappt zeigt der erste Tipp nur das Programm
until("Sender läuft", playing)
until("Der Download macht Platz", lambda: requests("Film abgebrochen"))
time.sleep(8); held = files(); time.sleep(8); assert files() == held, "Es wird neben dem Schauen geladen"
assert playing(), "Der Sender läuft nicht weiter"
shell("input keyevent 4"); until("Kleines Bild", lambda: find("Kleines Bild", False) or find("Beenden")); tap("Beenden"); until("Wiedergabe zu Ende", lambda: not playing())
until("Danach lädt er fertig", lambda: len(done()) == 2, 180)
downloads(); time.sleep(1); shot("dl-2-liste")

# Unterwegs, ohne Netz
flight(True); before = len(open(LOG).readlines())
tap("Das Boot"); until("Spielt ohne Netz", playing); until("Mit Ton", sounding)
a = position(); time.sleep(10); until("Bild und Ton laufen weiter", lambda: playing() and sounding()); shot("dl-3-spielt")
shell("input keyevent 90"); time.sleep(4); until("Vorspulen geht", playing); print("Stand:", a, position())
shell("input keyevent 127"); until("Angehalten", lambda: not playing())
shell("input keyevent 4"); time.sleep(1)
if find("Beenden"): tap("Beenden")
time.sleep(1); shell("am force-stop app.meinplayer"); open_app()
until("Start ohne Netz bietet die Downloads an", lambda: find("Kein Internet"), 60); shot("dl-4-ohne-netz")
downloads(); tap("Lola rennt"); until("Auch der zweite spielt ohne Netz", lambda: playing() and sounding())
shell("input keyevent 127"); shell("input keyevent 4"); time.sleep(1)
if find("Beenden"): tap("Beenden")
flight(False)
print("Anfragen inzwischen:", *open(LOG).readlines()[before:][:5])

# Löschen
until("Zurück bei den Downloads", lambda: find("Das Boot löschen") or shell("input keyevent 4") and None)
tap("Das Boot löschen"); until("Zurückholen möglich", lambda: find("Rückgängig")); shot("dl-5-geloescht")
until("Der Platz ist wieder frei", lambda: len(done()) == 1, 60)

# „Spielen“ im Kinderprofil
child(); assert not find("Lola rennt", False), "Das Kind sieht einen fremden Download"
build(); return_to_harbour("sp-4-wieder")
print("Rot im Hafen, leer, gebaut, nach dem Neustart:", *[f"{bricks(n):.3f}" for n in ("sp-2-offen", "sp-3-gebaut", "sp-4-wieder")])
assert bricks("sp-4-wieder") > bricks("sp-2-offen") + 0.02, "Die Stadt ist nach dem Neustart weg"

# Sternenreise: eine Seite in der Webansicht des Geräts, ohne jede Verbindung
shell("am force-stop app.meinplayer"); open_app(); tab("Spielen"); scroll_to("Sternenreise"); before = len(open(LOG).readlines()); tap("Sternenreise")
until("Die Sternenreise ist offen", lambda: any("SternenreiseActivity" in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l) and find("Zählen", False)); time.sleep(2); shot("st-1-start")
tap("Zählen", False); tap("Los geht's"); until("Die Aufgabe steht da", lambda: find("Aufgabe nochmal anhören") and find("Zurück zur Übersicht")); time.sleep(2); shot("st-2-aufgabe")
tap("Zurück zur Übersicht"); until("Zurück bei den Übungen", lambda: find("Zählen", False)); tap("Fertig"); until("Zurück in der App", lambda: find("Spielen"))
print("Anfragen während der Sternenreise:", *open(LOG).readlines()[before:][:5]); assert not crashes(), "\n".join(crashes())

# Kinderradio. Der Emulator nimmt den Testrechner als Proxy: Wolkenradio kommt so ohne Umbau der App von hier, und Mini Flux (https) ist weg.
shell("am force-stop app.meinplayer"); shell("settings put global http_proxy 10.0.2.2:18080"); time.sleep(2)
open_app(); tab("Spielen"); radio = len(requests("stream128")); ended = lambda: len(requests("Radio beendet"))
tap("Wolkenradio"); until("Das Radio spielt", lambda: sounding() and len(requests("stream128")) == radio + 1 and find("Das Radio spielt.")); shot("ra-1-spielt")
before = ended(); scroll_to("Klotzhafen", False); tap("Klotzhafen", False); until("Das Spiel ist offen", lambda: find("Los")); time.sleep(12); shot("ra-2-im-spiel")
assert ended() == before and sounding(), "Das Spiel hat das Radio beendet"
tap("Radio aus"); until("Der Knopf im Spiel schaltet es aus", lambda: ended() == before + 1); tap("Radio an"); until("und wieder ein", lambda: len(requests("stream128")) == radio + 2 and sounding())
shell("input keyevent 3"); until("Ausserhalb der App ist es still", lambda: ended() == before + 2)
shell("am force-stop app.meinplayer"); open_app(); tab("Spielen"); tap("Mini Flux"); until("Ein Sender, der weg ist, schläft", lambda: find("Das Radio schläft gerade."), 60); shot("ra-3-schlaeft")
shell("settings put global http_proxy :0")

assert not crashes(), "\n".join(crashes())
print("ALLES OK")
