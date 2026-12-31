"""Von der Probe zu 4.2 auf die fertige Version: Geladenes, Kinderprofil und gebaute Stadt müssen bleiben. Aufruf wie test.py"""
from laden import *

print(adb("install", "-r", "Alt.apk")); prepare()
open_app(); until("Vorspann der 4.0 vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.0 angemeldet")
print(adb("install", "-r", "Probe.apk")); open_app(); signed_in("Probe angemeldet"); assert "4.2 Probe" in version()
order("Das Boot", first=True); until("Der Film ist ganz da", done, 180); before = files()
child(); build(); return_to_harbour("up-1-probe")
shell("input keyevent 3"); time.sleep(2)

print(adb("install", "-r", APK)); assert "4.7" in version()
return_to_harbour("up-2-neu")
print("Rot im Hafen, leer, gebaut, Probe nach Neustart, neue Version:", *[f"{bricks(n):.3f}" for n in ("sp-2-offen", "sp-3-gebaut", "up-1-probe", "up-2-neu")])
assert bricks("up-2-neu") > bricks("sp-2-offen") + 0.02, "Die Stadt ist nach dem Update weg"
assert files() == before, "Das Update hat an den geladenen Dateien etwas geändert"
shell("am force-stop app.meinplayer"); open_app(); tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1); tap("Ich"); pin("2580")
flight(True); downloads(); shot("up-3-downloads"); tap("Das Boot"); until("Der Film aus der Probe spielt ohne Netz", lambda: playing() and sounding()); shot("up-4-spielt"); flight(False)
assert not crashes(), "\n".join(crashes())
print("ALLES OK")
