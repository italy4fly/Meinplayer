"""Über eine frühere Version installiert: Geladenes, Kinderprofil und gebaute Stadt müssen bleiben. Aufruf wie test.py
Liegt MeinPlayer-4.7.apk daneben (spielbuch.yml), geht es von der 4.7 aus, mit Ständen aus allen fünf Spielen. Sonst von der Probe zu 4.2 (update.yml)."""
from spielstand import *

# Je Spiel ein gültiger Stand, wie ihn die 4.7 schreibt, für die Spiele, in denen hier niemand wirklich spielt.
STAR = b'sternenreise 1\n{"v":1,"name":"Sternenkind","settings":{"voice":true,"sound":true,"auto":true,"capsOnly":false,"adapt":true,"explain":false,"slow":false,"calm":false,"len":5,"plan":4,"planStop":false,"theme":"mix"},"games":{"plus":{"level":2,"good":1,"rounds":9,"hist":[80,100]}},"stickers":[],"stars":3}'
PLAYED = dict(heldenkino=b"heldenkino 1\nseite:FOYER,0,0,0,BODY,PLACE\nheld:1", inselretter=b"inselretter 1\nseite:HOME,0,0\ngeholfen:0,1\nfarben:3,1,0,5", sternenreise=STAR)

def from_the_last():
    """Wie zu Hause: Auf der 4.7 wird gespielt und gekoppelt, 45 Minuten sind erlaubt, dann kommt die neue Version darüber."""
    print(adb("install", "-r", "MeinPlayer-4.7.apk")); prepare(); assert "4.7" in version()
    open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.7 angemeldet"); child()
    # Der Klotzhafen und die Würfelwelt schreiben ihren Stand selbst, die anderen bekommen einen hingelegt.
    build(); leave(); open_game("wuerfelwelt"); tap("Los"); time.sleep(6); shot("up47-1-wuerfelwelt"); leave()
    peer = couple(); shell(f"am force-stop {PKG}"); time.sleep(1); kid = mia()
    for g, text in PLAYED.items(): put(f"spielen/{g}-{kid}.txt", text)
    world = save("wuerfelwelt"); assert world.startswith(b"wuerfelwelt 1\n"), f"Die 4.7 hat keine Insel gespeichert: {world[:80]}"
    put(path("wuerfelwelt"), re.sub(rb"(\nvorrat:\D)\d+", rb"\g<1>7", world, count=1))
    rules = json.loads(inside("spielen/zeit.json")); assert "form" not in rules, f"Das ist nicht die Datei der 4.7: {rules}"
    print("Spielzeit in der 4.7:", rules); rules["kids"].setdefault(kid, {})["limit"] = 45; put("spielen/zeit.json", json.dumps(rules).encode())
    open_app(); until("Die 4.7 startet damit", lambda: front("MainActivity") and find("Profil wechseln"), 60); settings("Spielzeit für Mia"); until("45 Minuten gelten in der 4.7", lambda: find("45 Minuten am Tag", False)); shot("up47-2-alt")
    shell("input keyevent 3"); time.sleep(3); shell(f"am force-stop {PKG}"); old = {g: save(g) for g in GAMES}; print({g: len(t) for g, t in old.items()}); assert all(old.values()), "Nicht jedes Spiel hat einen Stand"

    print(adb("install", "-r", APK)); assert VERSION in version()
    open_app(); until("Nach dem Update noch angemeldet und bei den Eltern", lambda: front("MainActivity") and find("Profil wechseln") and find("Start"), 60); shot("up47-3-neu")
    NOTICE = "Neu gilt die Spielzeit für alle Geräte zusammen: 45 Minuten am Tag für Mia. Stimmt das so?"
    def kept():
        time.sleep(5); now = {g: save(g) for g in GAMES}; bad = [f"{g}: vorher {len(old[g])}, jetzt {len(now[g])} Bytes" for g in GAMES if now[g] != old[g]]
        assert not bad, "Nach dem Update sind Stände anders: " + "; ".join(bad)
    step("Alle fünf Spielstände sind Byte für Byte da", kept)
    def asks():
        settings(NOTICE); assert find("Passt") and find("Ändern"), "Unter der Frage fehlen die Knöpfe"; shot("up47-4-frage"); tap("Passt"); unlock()
        until("Beantwortet ist sie weg", lambda: not find("Neu gilt die Spielzeit", False)); scroll_to("Spielzeit für Mia"); assert find("45 Minuten am Tag", False), "Die 45 Minuten sind weg"; shot("up47-5-beantwortet")
        open_app(); settings("Spielzeit für Mia"); assert not find("Neu gilt die Spielzeit", False), "Die Frage kommt wieder"
    step("Die Frage nach der gemeinsamen Spielzeit", asks)
    def first():
        # Kommt das andere Gerät nach, findet es alle fünf Stände vor.
        open_app(); peer.spielbuch(); shas = {g: hashlib.sha256(t).hexdigest() for g, t in old.items()}
        peer.call("Alle fünf Stände kommen drüben an", lambda: all(peer.zeige("Mia", g).shas == [shas[g]] for g in GAMES), 150); peer.call("Und die 45 Minuten", lambda: "GRENZE 45" in peer.last("SPIELBUCH Mia"))
        for g in GAMES: print(g, peer.zeige("Mia", g))
    step("Nach dem Update gehen alle Stände zum zweiten Gerät", first)
    def opens():
        as_mia(); assert not find("schläft", False) and not find("schlafen", False), "Nach dem Update ist die Spielzeit schon um"
        for g in GAMES:
            open_game(g)
            if g != "sternenreise": tap("Los"); time.sleep(4)
            shot(f"up47-6-{g}"); leave()
        assert town(save("klotzhafen")) == town(old["klotzhafen"]), "Die Stadt ist anders"; assert b"held:1" in save("heldenkino") and b"geholfen:0,1" in save("inselretter") and b'"stars":3' in save("sternenreise"), "In einem Spiel fehlt, was vorher da war"
        lay = lambda t: [l for l in t.split(b"\n") if l.startswith((b"lage:", b"vorrat:"))]; assert lay(save("wuerfelwelt")) == lay(old["wuerfelwelt"]), "Die Insel ist anders"
    step("Alle fünf Spiele gehen damit auf", opens)
    peer.close(); all_good(); sys.exit()
if os.path.exists("MeinPlayer-4.7.apk"): from_the_last()

print(adb("install", "-r", "Alt.apk")); prepare()
open_app(); until("Vorspann der 4.0 vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.0 angemeldet")
print(adb("install", "-r", "Probe.apk")); open_app(); signed_in("Probe angemeldet"); assert "4.2 Probe" in version()
order("Das Boot", first=True); until("Der Film ist ganz da", done, 180); before = files()
child(); build(); return_to_harbour("up-1-probe")
shell("input keyevent 3"); time.sleep(2)

print(adb("install", "-r", APK)); assert VERSION in version()
return_to_harbour("up-2-neu")
print("Rot im Hafen, leer, gebaut, Probe nach Neustart, neue Version:", *[f"{bricks(n):.3f}" for n in ("sp-2-offen", "sp-3-gebaut", "up-1-probe", "up-2-neu")])
assert bricks("up-2-neu") > bricks("sp-2-offen") + 0.02, "Die Stadt ist nach dem Update weg"
assert files() == before, "Das Update hat an den geladenen Dateien etwas geändert"
shell("am force-stop app.meinplayer"); open_app(); tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1); tap("Ich"); pin("2580")
flight(True); downloads(); shot("up-3-downloads"); tap("Das Boot"); until("Der Film aus der Probe spielt ohne Netz", lambda: playing() and sounding()); shot("up-4-spielt"); flight(False)
assert not crashes(), "\n".join(crashes())
print("ALLES OK")
