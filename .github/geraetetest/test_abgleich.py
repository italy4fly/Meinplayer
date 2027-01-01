"""Ein Gerät ist schon auf der neuen Version, das andere noch auf 4.7: Favoriten, Fortschritt und Profile gleichen sich ab wie immer, und die Spielstände stört das nicht. Aufruf wie test.py
Gegenstelle.jar stammt hier aus dem Code der 4.7, sie kennt noch kein Spielbuch. Siehe spielbuch.yml."""
from spielstand import *

print(adb("install", "-r", APK)); prepare(); assert VERSION in version()
open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet"); child(); build()
as_mia(); mine = save("klotzhafen"); assert town(mine).count(";") >= 1, f"Gebaut ist fast nichts: {mine[-200:]}"
peer = couple()

def both():
    until("Mias Profil kommt drüben an", lambda: "Mia" in peer.last("FAVORITEN") or peer.say("jetzt") or time.sleep(3), 60); reached(peer, "Die 4.7 erreicht die neue App von sich aus")
    as_parent(); tab("Filme"); tap("Das Boot"); until("Ihr Favorit ist hier", lambda: find("Gemerkt")); shot("alt-1-favorit"); shell("input keyevent 4")
    # Diesen Film hat die 4.7 eben erst in [reached] gemerkt, lange nach dem Koppeln.
    tab("Filme"); tap("Lola rennt"); until("Auch der von eben", lambda: find("Gemerkt")); shell("input keyevent 4")
    tab("Filme"); tap("Good Bye Lenin"); tap("Merken"); until("Hier gemerkt", lambda: find("Gemerkt")); had = peer.last("FAVORITEN")
    peer.call("Und unserer ist drüben", lambda: "movie:2" in peer.last("FAVORITEN").split("WEITER")[0]); assert "movie:2" not in had.split("WEITER")[0], f"Er war dort schon vorher: {had}"
step("Favoriten und Profile in beide Richtungen", both)

def alone():
    assert not peer.count("SPIELBUCH") and not peer.count("FEHLER"), "Diese Gegenstelle ist gar nicht die alte"
    as_mia(); assert save("klotzhafen") == mine, "Der Abgleich hat am Hafen etwas geändert"; assert not find(SECOND, False), "Es gibt einen zweiten Stand"
    open_game("klotzhafen"); tap("Los"); time.sleep(4); shot("alt-2-hafen"); assert town(save("klotzhafen")) == town(mine), "Im Hafen steht etwas anderes"; leave()
step("Der Hafen bleibt, wie er war", alone)
peer.close(); all_good()
