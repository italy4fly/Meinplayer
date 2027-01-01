"""Wie zu Hause: Die 4.8 ist eingerichtet und mit einem zweiten Gerät gekoppelt, dann kommt die neue Version darüber. Nichts darf fehlen. Aufruf wie test.py
ART sagt, welche App: handy, fold, tv, fernbedienung oder auto. Die 4.8 liegt als Vorher.apk daneben, bei auto zusätzlich Vorher-Auto.apk und MeinPlayer-Auto.apk. Siehe von48.yml."""
import spielstand as S
from spielstand import *

ART = os.environ["ART"]; OLD = "4.8"
PKG = {"tv": "app.meinplayer.tv", "fernbedienung": "app.meinplayer.fernbedienung"}.get(ART, "app.meinplayer")
S.PKG, S.HOME = PKG, f"/data/data/{PKG}/files"
root("id")  # Gleich zu Beginn: Ohne su startet adb dafür neu, und dabei gingen die Wege zur Gegenstelle verloren.

# ---- Was auf dem Gerät gespeichert ist ----

def number(app=PKG): v = shell(f"dumpsys package {app} | grep versionName").strip(); print(app, v); return v
def read(path):
    try: return json.loads(inside(path))
    except ValueError: return None
def owner():
    """Das Profil der Eltern."""
    return next(p for p in read("family.json")["profiles"] if not p.get("child"))
def snapshot():
    """Alles, was nach dem Update noch gleich sein muss. Weggelassen ist nur, was sich auch ohne Update ändert: wann zuletzt abgeglichen wurde."""
    vault = root(f"cat /data/data/{PKG}/shared_prefs/vault.xml"); assert b'"zugaenge"' in vault, "Kein gespeicherter Zugang: Zwei leere Dateien wären auch gleich"
    family, link, notes, time_, book, loads = (read(p) for p in ("family.json", "geraete.json", "am-geraet.json", "spielen/zeit.json", "spielbuch.json", "downloads/liste.json"))
    return dict(
        profile=family, erinnerungen=notes, geraete=link and dict(id=link["id"], peers=sorted((p["id"], p["name"]) for p in link.get("peers", []))),
        spielzeit=time_ and dict(kids={k: {n: v.get(n) for n in ("limit", "hidden", "free")} for k, v in time_.get("kids", {}).items()}, **{k: time_.get(k) for k in ("form", "ask", "late", "away")}),
        spielbuch=book and dict(me=book["me"], kids={k: {n: v.get(n) for n in ("limit", "shown", "counts", "radio", "stations", "saves")} for k, v in book.get("book", {}).get("kids", {}).items()}),
        radio=read("spielen/radio.json"), spiele=sums("spielen/*.txt"), texte=sums("spielbuch/*.txt"),
        downloads=loads and [(d["id"], d.get("stage"), d.get("total")) for d in loads["items"]], dateien=files() if ART in ("handy", "fold") else None,
        zugang=hashlib.sha256(vault).hexdigest(), googletv=sums("googletv.key"),
    )
def differences(a, b, at=""):
    """Wo sich zwei Stände unterscheiden. Die Werte selbst stehen nur gekürzt da."""
    if isinstance(a, dict) and isinstance(b, dict): return [d for k in sorted({*a, *b}, key=str) for d in differences(a.get(k), b.get(k), f"{at}/{k}")]
    if isinstance(a, list) and isinstance(b, list) and len(a) == len(b): return [d for i, (x, y) in enumerate(zip(a, b)) for d in differences(x, y, f"{at}/{i}")]
    return [] if a == b else [f"{at}: vorher {str(a)[:90]}, jetzt {str(b)[:90]}"]
def compare(old):
    """Sofort nach dem ersten Start der neuen Version, bevor jemand etwas tut."""
    bad = differences(old, snapshot()); assert not bad, "Nach dem Update ist anders: " + "; ".join(bad[:20])
def rich(d, *more):
    """Ohne das hier bewiese der Vergleich nichts: Steht in der 4.8 wirklich alles da?"""
    people = d["profile"]["profiles"]; mia = next(p for p in people if p["name"] == "Mia"); parent = next(p for p in people if not p.get("child"))
    found = {
        "zwei Profile": len(people) == 2, "Mias Farbe": mia.get("color") == 3, "Mias Avatar": mia.get("look"), "PIN": d["profile"].get("pin"), "Schlüssel der Kopplung": d["profile"].get("link"), "gekoppeltes Gerät": d["geraete"]["peers"],
        "Favoriten": {"movie:1", "live:zdf"} <= set(parent["data"].get("favorites", [])), "Weiterschauen": "movie:3" in parent["data"].get("progress", {}), "Freigaben": mia.get("access"),
        "45 Minuten": any((k.get("limit") or {}).get("value") == 45 for k in d["spielbuch"]["kids"].values()), "Spielstände": len(d["spiele"]) if ART != "fernbedienung" else d["texte"],
    }
    missing = [k for k, v in found.items() if not v and not (ART == "fernbedienung" and k in ("PIN", "Mias Farbe", "Mias Avatar", "Freigaben"))] + [what for what, there in more if not there]
    print("In der 4.8 steht:", {k: bool(v) for k, v in found.items()}, flush=True); assert not missing, f"Der Test hat in der 4.8 nicht alles eingerichtet: {missing}"

def furnish():
    """Farben, Avatare, ein Favorit, ein angefangener Film und Spielstände, geschrieben wie von der 4.8. Die App ist dabei zu."""
    shell(f"am force-stop {PKG}"); time.sleep(1); family = read("family.json")
    for p in family["profiles"]:
        child = p.get("child", False); p["color"] = 3 if child else 4; p["look"] = dict(figure=1, skin=3, hair=2, hairColor=4, face=1, extra=1)
        if not child: p["data"] = {**p.get("data", {}), "favorites": ["live:zdf"], "progress": {"movie:3": dict(positionMs=1_800_000, durationMs=4_800_000, updatedAt=int(time.time() * 1000))}}
        if child and ART != "fernbedienung":
            for g, text in PLAYED.items(): put(f"spielen/{g}-{p['id']}.txt", text)
    put("family.json", json.dumps(family).encode())
def limit(peer):
    """45 Minuten am Tag, von den Eltern auf dem anderen Gerät eingestellt."""
    peer.zeit("Mia", "grenze 45"); peer.call("45 Minuten gelten auch hier", lambda: any((k.get("limit") or {}).get("value") == 45 for k in (read("spielbuch.json") or {}).get("book", {}).get("kids", {}).values()))
def still_paired(peer):
    """Ohne neuen Code: Das andere Gerät erreicht die App, und was dort dazukommt, steht danach hier."""
    peer.meet("Gegenstelle erreicht die neue Version, ohne neu zu koppeln"); peer.say("favorit movie:2")
    peer.call("Ein neuer Favorit von drüben kommt an", lambda: "movie:2" in owner()["data"].get("favorites", []))
def away(): shell("input keyevent 3"); time.sleep(4)
def update(): put_on(APK); v = number(); assert VERSION in v and OLD not in v, f"Die neue Version liegt nicht über der 4.8: {v}"

# ---- Handy und Fold ----

PENDING = r"Alarm\{[^}]*\bapp\.meinplayer\}\s+tag=\*w?alarm\*:app\.meinplayer\.WECKER"
def alarm():
    """Nur was noch aussteht: Weiter unten führt Android auch Buch über frühere Wecker."""
    return re.search(PENDING, shell("dumpsys alarm")) is not None

def phone():
    put_on("Vorher.apk"); prepare(); assert OLD in number()
    open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.8 angemeldet")
    order("Das Boot", first=True); until("Der Film ist ganz da", done, 180); child()
    # Klotzhafen und Würfelwelt schreiben ihren Stand selbst, die anderen Spiele bekommen einen hingelegt.
    build(); leave(); open_game("wuerfelwelt"); tap("Los"); time.sleep(6); leave(); furnish()
    peer = couple(); peer.spielbuch(); peer.call("Mia ist drüben", lambda: "Mia" in peer.last("FAVORITEN") and peer.count("SPIELBUCH Mia")); limit(peer)
    # Ein Sender, den es nicht gibt: Sonst verschöbe das echte Programm die Sendung vielleicht.
    shell(f"am force-stop {PKG}"); time.sleep(1); begin = int(time.time()) + 20 * 3600; notes = read("am-geraet.json"); me = owner()["id"]
    notes["reminders"] = [dict(id="eprobe", owner=me, channel="probesender", name="Probesender", title="Probe der Erinnerung", start=begin, end=begin + 3600, setAt=int(time.time()))]; notes["searches"] = {me: ["Bergdorf"]}
    put("am-geraet.json", json.dumps(notes).encode()); open_app(); until("Die 4.8 startet damit", lambda: front("MainActivity") and find("Profil wechseln"), 60); until("Der Wecker der 4.8 ist gestellt", alarm); time.sleep(5); shot("von48-1-alt"); away()
    old = snapshot(); rich(old, ("Download", old["downloads"]), ("Videodatei", old["dateien"]), ("alle fünf Spiele", len(old["spiele"]) == 5), ("Erinnerung", old["erinnerungen"]["reminders"]), ("letzte Suche", old["erinnerungen"]["searches"]))
    town_, kept_files = town(save("klotzhafen")), files()

    update(); step("Der Wecker steht wieder, bevor jemand die App öffnet", lambda: until("Wecker gestellt", alarm, 60))
    open_app(); until("Nach dem Update noch angemeldet und bei den Eltern", lambda: front("MainActivity") and find("Profil wechseln") and find("Start"), 60); time.sleep(6); shot("von48-2-neu"); away()
    step("Alles Gespeicherte ist noch da und unverändert", lambda: compare(old))
    def seen():
        open_app(); tab("Start"); until("Weiterschauen mit dem angefangenen Film", lambda: find("Weiterschauen", False) and find("Lola rennt", False))
        tab("Filme"); tap("Das Boot"); until("Der Favorit ist gemerkt", lambda: find("Gemerkt")); shot("von48-3-favorit"); fresh(); tab("Suche"); scroll_to("Eine Sendung vorgemerkt"); shot("von48-4-erinnerung")
    step("Weiterschauen, Favorit und Erinnerung sind zu sehen", seen)
    step("Noch gekoppelt", lambda: (open_app(), still_paired(peer)))
    def time_kept():
        as_parent(); settings("Spielzeit für Mia"); assert find("45 Minuten am Tag", False), "Die 45 Minuten sind weg"; assert not find("Neu gilt die Spielzeit", False), "Die Frage aus der 4.8 kommt noch einmal"; shot("von48-5-spielzeit")
    step("Die Spielzeit gilt ohne neue Frage", time_kept)
    def harbour_kept():
        as_mia(); assert not find("schläft", False), "Nach dem Update ist die Spielzeit schon um"; open_game("klotzhafen"); tap("Los"); time.sleep(4); shot("von48-6-hafen"); leave()
        assert town(save("klotzhafen")) == town_, "Die Stadt ist anders"; assert len(heads("klotzhafen")) == 1, "Aus einem Spielstand sind zwei geworden"; as_parent()
    step("Mia spielt weiter, hinaus geht es mit der alten PIN", harbour_kept)
    def offline():
        assert files() == kept_files, "Das Update hat an den geladenen Dateien etwas geändert"
        flight(True); downloads(); tap("Das Boot"); until("Der geladene Film spielt ohne Netz", lambda: playing() and sounding()); shot("von48-7-offline"); shell("input keyevent 127")
    step("Der Download spielt ohne Netz", offline); flight(False); peer.close()

# ---- Fernseher ----

def same_network():
    """Der Rechner mit der Gegenstelle steht bei 10.0.2.2. Im Abbild mit Android 9 liegt die App dahinter in einem eigenen Netz und sucht nur dort. Darum bekommt der Rechner in diesem Netz eine zweite Adresse, die auf ihn umgeleitet wird."""
    own = re.search(r"inet (\d+\.\d+\.\d+)\.\d+/24 .*?(?:radio0|wlan0|eth0)", shell("ip -4 addr")); assert own, "Kein Netz: " + shell("ip -4 addr")
    if own[1] == "10.0.2": return
    near = f"{own[1]}.77"; root(f"iptables -t nat -A OUTPUT -d {near} -j DNAT --to-destination 10.0.2.2")
    print("Umleitung:", root("iptables -t nat -S OUTPUT").decode().strip(), flush=True); until(f"Die Gegenstelle ist unter {near} zu erreichen", lambda: "1 received" in shell(f"ping -c 1 -W 3 {near}"), 60)

def television():
    import fernsehen as T
    put_on("Vorher.apk"); assert OLD in number(); adb("logcat", "-G", "8M"); adb("logcat", "-c")
    shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    same_network(); T.start_tv(); T.sign_in_by_phone(); until("4.8 angemeldet", lambda: find("Jetzt im Fernsehen"), 60); T.add_child(); T.cards()
    T.press("ok"); until("Klotzhafen ist offen", lambda: T.front("KlotzhafenActivity")); time.sleep(5); T.press("ok"); time.sleep(2); [T.press("runter", "rechts", "rechts", "ok", "ok", "rechts", "ok", "rechts", "ok") for _ in range(4)]; time.sleep(4)
    furnish(); peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1"); T.pair(peer)
    peer.call("Gegenstelle kennt den Fernseher und Mia", lambda: ":8898" in peer.last("GERAETE") and "Mia" in peer.last("FAVORITEN")); peer.spielbuch(); peer.call("Mias Spielbuch ist drüben", lambda: peer.count("SPIELBUCH Mia")); limit(peer)
    time.sleep(3); shot("von48-1-alt"); away(); old = snapshot(); rich(old, ("vier Spiele", len(old["spiele"]) == 4)); before = town(save("klotzhafen"))

    update(); T.start_tv(); until("Nach dem Update fragt er, wer schaut, und nicht nach dem Zugang", lambda: find("Wer schaut?"), 60); time.sleep(4); shot("von48-2-neu")
    step("Alles Gespeicherte ist noch da und unverändert", lambda: compare(old))
    def parents():
        T.press("links", "links", "links"); until("Stefan ist gewählt", lambda: "Stefan" in T.focus() or T.press("rechts")); T.press("ok"); T.secret(must=True)
        until("Weiterschauen mit dem angefangenen Film", lambda: find("Weiterschauen") and find("Lola rennt", False), 60); shot("von48-3-start")
    step("Die alte PIN öffnet das Profil der Eltern, und der angefangene Film steht da", parents)
    step("Noch gekoppelt", lambda: still_paired(peer))
    def harbour_kept():
        T.watch("Mia"); T.cards(); T.press("ok"); until("Klotzhafen ist offen", lambda: T.front("KlotzhafenActivity")); time.sleep(5); T.press("ok"); time.sleep(3); shot("von48-4-hafen")
        assert town(save("klotzhafen")) == before, "Die Stadt ist anders"; assert len(heads("klotzhafen")) == 1, "Aus einem Spielstand sind zwei geworden"
    step("Mia spielt weiter", harbour_kept); peer.close()

# ---- Fernbedienung ----

def remote():
    TV = os.path.dirname(LOG); lines = lambda text: [l for l in open(f"{TV}/fernseher.log") if text in l]
    def start(): shell(f"am start -n {PKG}/app.meinplayer.MainActivity")
    def keys(): return find("Bereit") and find("Einschalten")
    shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed")
    adb("logcat", "-G", "8M"); adb("logcat", "-c"); put_on("Vorher.apk"); assert OLD in number()
    start(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); until("Frage nach dem Fernseher", lambda: find("Welcher Fernseher?"), 60)
    # Einen Fernseher finden kann der Emulator nicht, also wird einer eingetragen, wie in test_fernbedienung.py.
    furnish(); family = read("family.json"); family["tv"] = dict(id="test", name="Wohnzimmer TV", host="10.0.2.2"); put("family.json", json.dumps(family).encode()); start()
    def samsung():
        n = find("Samsung Stube")
        if n is None and (again := find("Nochmal suchen") or find("Nochmal versuchen")) is not None: tap_node(again); time.sleep(4)
        return n
    until("Samsung im WLAN gefunden", samsung, 90)
    # Der Versuch mit Google TV gelingt hier nicht, legt aber den Schlüssel an, mit dem sich die App dort ausweist.
    tap("Über Wohnzimmer TV mit Code verbinden"); until("Google TV antwortet nicht", lambda: find("Keine Antwort", False)); until("Wieder der Samsung", samsung, 90); tap("Samsung Stube")
    until("Mit dem Samsung verbunden", lambda: find("Verbunden mit Samsung Stube", False)); tap("Klappt, fertig"); until("Angebot, von selbst zu starten", lambda: find("Immer gleich da")); tap("Später"); until("Die Tasten", keys)
    peer = Peer("Gegenstelle"); peer.say("name Stefan"); peer.say("favorit movie:1")
    def devices(): tap("Profil wechseln"); tap("Einstellungen"); scroll_to("Geräte abgleichen"); tap("Geräte abgleichen")
    connect(PKG, peer, devices); peer.ask("kind Mia", "FAVORITEN "); peer.spielbuch(); sha_ = peer.stand("Mia", "klotzhafen", harbour(7)); peer.call("Der Spielstand liegt auf der Fernbedienung", lambda: f"{sha_}.txt" in sums("spielbuch/*.txt"), 120); limit(peer)
    shell(f"am force-stop {PKG}"); start(); until("Die Tasten", keys, 60); time.sleep(3); shot("von48-1-alt"); away(); old = snapshot()
    rich(old, ("Fernseher", old["profile"].get("tv")), ("Draht zum Fernseher", (old["profile"].get("controls") or {}).get("test", {}).get("token")), ("Schlüssel für Google TV", old["googletv"]), ("Farbe", owner().get("color") is not None))

    # Neu in 4.9 und nur einmal: Gekoppelt soll sie auch im Akkubetrieb weitergeben.
    ASKS = "Auch im Akkubetrieb weitergeben?"; update(); start(); until("Nach dem Update kommt nur die Frage nach dem Akkubetrieb", lambda: find(ASKS), 60); shot("von48-2-frage"); tap("Nein"); until("Danach gleich die Tasten", lambda: keys() and not find(ASKS), 60); time.sleep(4); shot("von48-3-neu"); away()
    old["profile"]["reachAsked"] = True  # Das ist die gemerkte Antwort, und mehr darf sich nicht geändert haben.
    step("Alles Gespeicherte ist noch da und unverändert", lambda: compare(old))
    def obeys():
        start(); until("Die Tasten", keys); asked, loud, known = (len(lines(f"SAMSUNG {t}")) for t in ("verbunden fragt", "KEY_VOLUP", "verbunden mit Schlüssel")); tap("Lauter")
        until("Der Samsung wird lauter", lambda: len(lines("SAMSUNG KEY_VOLUP")) > loud); assert len(lines("SAMSUNG verbunden mit Schlüssel")) > known and len(lines("SAMSUNG verbunden fragt")) == asked, "Der Samsung musste neu fragen"
    step("Der Fernseher gehorcht, ohne neu zu fragen", obeys)
    step("Noch gekoppelt", lambda: still_paired(peer))
    def returned():
        peer.spielbuch("leer"); peer.call("Der Spielstand kommt von der Fernbedienung unverändert zurück", lambda: peer.zeige("Mia", "klotzhafen").shas == [sha_], 120)
    step("Sie bewahrt den Spielstand weiter auf", returned); peer.close()

# ---- MeinPlayer Auto ----

def car():
    """Beide Apps werden ersetzt, erst MeinPlayer, dann MeinPlayer Auto. Dazwischen ist eine alt und eine neu."""
    import autoanzeige as A
    def phone_page(what): shell(f"am force-stop {A.CAR}; am start -n {A.CAR}/.PhoneActivity"); until(what, lambda: find("MeinPlayer gefunden."), 60)
    def prefs(): return {e.get("name"): e.get("value") or e.text for e in ET.fromstring(root(f"cat /data/data/{A.CAR}/shared_prefs/auto.xml"))}
    put_on("Vorher.apk"); put_on("Vorher-Auto.apk"); prepare(); assert OLD in number() and OLD in number(A.CAR)
    open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("4.8 angemeldet"); phone_page("In der 4.8 finden sich die beiden"); A.home()
    # Die Farben in autoanzeige.py gelten erst ab 4.9. Ob in der 4.8 etwas läuft, sagen Bericht, Ton und Anbieter.
    A.dock(); now = A.Since(); A.page(); A.wait("Die Seite der 4.8 ist im Auto", lambda: now.said(r"Geöffnet auf einer zweiten Anzeige \(Auto\)")); time.sleep(20); A.touch(A.LIVE); time.sleep(12); now = A.Since(); A.touch(A.ROWS[0]); A.runs(now, "Sender in der 4.8"); A.picture("von48-1-alt")
    shell(f"am force-stop {A.CAR}"); A.over("In der 4.8 beendet"); time.sleep(1)
    # „Ausfüllen“, wie es der Knopf im Auto speichert
    place = f"/data/data/{A.CAR}/shared_prefs/auto.xml"; text = root(f"cat {place}").replace(b"</map>", b'    <boolean name="fill" value="true" />\n</map>'); local = f"{OUT}/hinein"; open(local, "wb").write(text)
    adb("push", local, "/data/local/tmp/hinein"); root(f"cat /data/local/tmp/hinein > {place}"); kept = prefs(); assert kept.get("fill") == "true" and len(kept["events"]) > 100, f"In der 4.8 steht nicht alles: {list(kept)}"
    shell("am force-stop app.meinplayer"); time.sleep(1); old = snapshot(); A.undock()

    update(); phone_page("Neu und alt nebeneinander finden sich"); put_on("MeinPlayer-Auto.apk"); v = number(A.CAR); assert VERSION in v and OLD not in v, f"Die neue Auto-App liegt nicht über der alten: {v}"
    phone_page("Beide neu finden sich"); shot("von48-2-neu"); shell(f"am force-stop {A.CAR}"); time.sleep(1)
    def own():
        now = prefs(); assert now.get("fill") == "true", "„Ausfüllen“ ist vergessen"
        # Der Bericht behält nur die letzten 300 Zeilen, die ältesten dürfen also hinausfallen.
        gone = [l for l in kept["events"].split("\n")[-50:] if l and l not in now["events"]]; assert not gone, f"Im Bericht fehlt: {gone[:3]}"
    step("Bildgrösse und Bericht der Auto-App sind noch da", own); step("In MeinPlayer ist alles unverändert", lambda: compare(old))
    def plays():
        A.home(); A.dock(); A.visit("Senderliste", (A.LIVE, A.AT_LIVE)); now = A.Since(); A.touch(A.ROWS[0]); A.runs(now, "Sender nach dem Update"); A.picture("von48-3-auto"); A.controls(A.QUIT); A.over("Beendet"); A.single(); A.undock()
    step("Im Auto läuft ein Sender, ohne neu anzumelden", plays)

{"handy": phone, "fold": phone, "tv": television, "fernbedienung": remote, "auto": car}[ART]()
all_good()
