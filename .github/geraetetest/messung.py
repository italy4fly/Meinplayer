"""Messplatz: zwei Stände der App (A = alt, B = neu) abwechselnd auf demselben Emulator, mit denselben Handgriffen und denselben Daten. Aufruf wie test.py, daneben liegen A.apk und B.apk mit gleicher Unterschrift und Nummer.
ORT ist handy, tablet oder tv; FOLGE nennt die Stände der Reihe nach; TEIL ist seiten (Kaltstart, Seiten, Film), spiele (Anmeldeseite, Kinderseite, Spiele) oder sternenreise; MINUTEN: Danach beginnt kein Durchgang mehr, der nicht hineinpasst. Ausgewertet wird in messtabelle.py."""
import gzip, json, os
ORT = os.environ["ORT"]; TV = ORT == "tv"; TEIL = os.environ["TEIL"]
if TV: from fernsehen import *
else:
    from laden import *
    import laden, wild
    laden.scroll_to = scroll_to = wild.scroll_to
    PKG = "app.meinplayer"
import messtabelle
END = time.time() + 60 * float(os.environ.get("MINUTEN") or 30); ALL, GONE = [], []; SESSION = dict(stand="?", nr=-1); TICK = os.sysconf("SC_CLK_TCK")
HOME = f"{PKG}/app.meinplayer." + ("tv.TvActivity" if TV else "MainActivity")
GAMES = [("Klotzhafen", "KlotzhafenActivity"), ("Heldenkino", "HeldenkinoActivity"), ("Inselretter", "InselretterActivity"), ("Würfelwelt", "WuerfelweltActivity")]
if TEIL == "sternenreise": GAMES = [("Sternenreise", "SternenreiseActivity")]

# --- Ablesen ---

def qemu():
    """Rechenzeit des ganzen Emulators samt seiner Grafik, in ms."""
    best = 0
    for p in filter(str.isdigit, os.listdir("/proc")):
        try:
            if "qemu-system" in os.readlink(f"/proc/{p}/exe"): f = open(f"/proc/{p}/stat").read().rsplit(")", 1)[1].split(); best = max(best, (int(f[11]) + int(f[12])) * 1000 / TICK)
        except OSError: pass
    return best
def pid(): return (shell(f"pidof {PKG}").split() or ["0"])[0]
def threads(p):
    """Rechenzeit der App in ms: ganz, Hauptfaden, Malfaden. Die Fäden auf die Mikrosekunde, wo Android es verrät."""
    out = shell(f"cat /proc/{p}/stat; grep -H . /proc/{p}/task/*/comm /proc/{p}/task/*/schedstat 2>/dev/null; cat /proc/{p}/task/*/stat 2>/dev/null")
    rows = [l for l in out.splitlines() if re.match(r"\d+ \(", l)]; ticks = lambda l: sum(map(int, l.rsplit(")", 1)[1].split()[11:13])) * 10
    if not rows: return 0, 0, 0
    fine = {t: int(ns) / 1e6 for t, ns in re.findall(r"/task/(\d+)/schedstat:(\d+) ", out)}; paint = [t for t, c in re.findall(r"/task/(\d+)/comm:(.*)", out) if c.strip() == "RenderThread"]
    if p in fine and paint: return ticks(rows[0]), fine[p], sum(fine.get(t, 0) for t in paint)
    return ticks(rows[0]), sum(ticks(l) for l in rows[1:] if l.startswith(f"{p} (")), sum(ticks(l) for l in rows[1:] if "(RenderThread)" in l)
def frames(text, since):
    """Alle Bilder mit ihren Zeiten in ms: Hauptfaden, Malfaden, Grafik, ganz, und ob es zu spät kam."""
    out = {}; head = None
    for l in text.splitlines():
        if l.startswith("Flags,"): head = [h for h in l.strip().split(",") if h]; continue
        if head and re.match(r"\d+,", l):
            v = dict(zip(head, map(int, l.strip().strip(",").split(","))))
            if v["IntendedVsync"] < since or not 0 < v["FrameCompleted"] < 1 << 62: continue
            t = lambda a, b: round((v[b] - v[a]) / 1e6, 2) if 0 < v.get(a, 0) < 1 << 62 and v[a] <= v.get(b, 0) < 1 << 62 else None
            out[v["IntendedVsync"]] = (t("HandleInputStart", "SyncQueued"), t("SyncStart", "SwapBuffers"), t("SwapBuffers", "GpuCompleted"), t("IntendedVsync", "FrameCompleted"), int(v["FrameCompleted"] > v["FrameDeadline"]) if "FrameDeadline" in v else None)
        elif l.startswith("---"): head = head if "PROFILEDATA" in l else None
    return list(out.values())
def measure(name, act, settle=1.5, fresh=False):
    """Ein Handgriff: davor auf null stellen, danach ablesen. [act] kann eine eigene Zahl in ms liefern. @param fresh Die App ist noch nicht da"""
    p = None if fresh else pid(); shell(f"dumpsys gfxinfo {PKG} reset > /dev/null"); since = int(float(shell("cat /proc/uptime").split()[0]) * 1e9)
    a = (0, 0, 0) if fresh else threads(p); q = qemu(); own = act(); time.sleep(settle); q = qemu() - q
    b = threads(pid()); text = shell(f"dumpsys gfxinfo {PKG} framestats"); n = re.search(r"Total frames rendered:\s+(\d+)", text)
    ALL.append(dict(SESSION, name=name, ms=own if isinstance(own, int) and own else None, n=int(n[1]) if n else 0, app=b[0] - a[0], ui=round(b[1] - a[1], 2), rt=round(b[2] - a[2], 2), qemu=q, f=frames(text, since)))
def memory(name):
    """In MB. „Graphics“ meldet der Emulator immer als null."""
    text = shell(f"dumpsys meminfo {PKG}"); pick = lambda what: int(next(iter(re.findall(what + r"\s+(\d+)", text)), 0)) / 1024
    ALL.append(dict(SESSION, name=name, mem=dict(ganz=pick(r"TOTAL(?: PSS:)?"), java=pick("Java Heap:"), nativ=pick("Native Heap:"), code=pick("Code:"))))

# --- Handgriffe ---

def size(): return tuple(map(int, re.findall(r"cur=(\d+)x(\d+)", shell("dumpsys window displays"))[0]))
def swipe(a, b, ms=250): w, h = size(); return lambda: shell(f"input swipe {w // 2} {h * a // 100} {w // 2} {h * b // 100} {ms}") and None
def rest(name, secs=5): time.sleep(2); measure(name, lambda: time.sleep(secs), 0)
def centre(n): x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); return (x1 + x2) // 2, (y1 + y2) // 2
def at(text, exact=True): return centre(until(f"„{text}“", lambda: find(text, exact)))
def tab_at(name): hits = until(f"Reiter {name}", lambda: [n for n in screen() if name in (n.get("text"), n.get("content-desc"))]); return centre(max(hits, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1])))
def tapper(p): return lambda: shell(f"input tap {p[0]} {p[1]}") and None
def keys(names, gap=.15): return lambda: shell("; ".join(f"input keyevent {KEYS[n]}; sleep {gap}" for n in names.split())) and None
def moving(on): shell(f"settings put global animator_duration_scale {int(on)}")
def once(name):
    """Ein Bild je Stand, zum Nachsehen, ob wirklich das gemessen wird, was gemeint ist."""
    if SESSION["nr"] in (0, 1): shot(f"{SESSION['stand']}-{name}")
def attempt(what, work):
    """Ein Abschnitt, der misslingt, fehlt in der Tabelle und wird am Schluss genannt; die übrigen kommen trotzdem dran."""
    began = time.time()
    try: work(); print(f"-- {what}: {time.time() - began:.0f} s", flush=True)
    except (SystemExit, Exception) as e:
        GONE.append(f"{SESSION} {what}: {type(e).__name__} {str(e)[:200]}"); print("!!", GONE[-1], flush=True)
        if "antwortet nicht mehr" in str(e): raise

def cold(name, mode, times=3):
    """Ganz neu gestartet. „verify“ ist der Zustand gleich nach dem Einspielen, „speed-profile“ der nach einer Nacht am Ladegerät, wenn Android die Startprofile der Bibliotheken verarbeitet hat."""
    said = shell(f"cmd package compile -m {mode} -f {PKG}").strip()
    if "Success" not in said: print(f"Übersetzen mit {mode}: {said[:200]}", flush=True)
    for _ in range(times):
        shell(f"am force-stop {PKG}"); time.sleep(2)
        measure(name, lambda: int(next(iter(re.findall(r"TotalTime: (\d+)", shell(f"am start -W -n {HOME}"))), 0)), 4, fresh=True)
def starts():
    cold("Kaltstart frisch eingespielt", "verify"); shell(f"am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n {PKG}/androidx.profileinstaller.ProfileInstallReceiver"); time.sleep(1)
    cold("Kaltstart mit Profil", "speed-profile"); shell(f"cmd package compile -m speed -f {PKG}")

def opened(activity):
    """Was Android selbst als Dauer bis zum ersten Bild der Seite aufgeschrieben hat."""
    for _ in range(10):
        hit = re.findall(rf"\[\d+,\d+,[^,]*{activity},(\d+)", shell("logcat -d -b events -s wm_activity_launch_time"))
        if hit: return int(hit[-1])
        time.sleep(.5)
def games(go):
    """[go] stellt die Wahl auf die Karte und sagt, wie man sie öffnet."""
    for title, activity in GAMES:
        def one():
            tap_it = go(title); time.sleep(1); shell("logcat -b events -c"); measure(f"{title} öffnen", lambda: tap_it() or opened(activity), 4)
            assert any(activity in l for l in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in l), f"{title} liegt nicht vorn"
            if TEIL == "sternenreise": time.sleep(8); once(title)
            else:
                # Hinein ins Spiel: erst dort malt es dauernd.
                if TV: press("ok")
                else: tap_node(until("Los", lambda: find("Los")))
                time.sleep(4); measure(f"{title} läuft", lambda: time.sleep(5), 0); once(title)
            memory(f"Speicher in {title}")
        attempt(title, one); shell(f"am start -n {HOME}"); time.sleep(2)

# --- Handy und Tablet ---

def typing():
    """Im Feld auf der Anmeldeseite tippen und wieder löschen, jeder Stand zweimal, bevor jemand angemeldet ist."""
    time.sleep(20)  # Ein frisch gestarteter Emulator hat noch mit sich selbst zu tun.
    for nr, stand in enumerate("ABAB" if os.environ["FOLGE"][0] == "A" else "BABA"):
        SESSION.update(stand=stand, nr=nr); put_on(f"{stand}.apk"); shell(f"pm clear {PKG}"); shell(f"cmd package compile -m speed -f {PKG}"); moving(False); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); time.sleep(3)
        tap_node(next(n for n in screen() if n.get("class") == "android.widget.EditText")); time.sleep(3); moving(True)
        for turn in range(6):
            a, b = len(ALL), lambda: shell("input text abcdefgh") and None
            measure("Anmeldung tippen", b, 1); measure("Anmeldung löschen", lambda: shell("input keyevent 67 67 67 67 67 67 67 67") and None, 1)
            if not turn: del ALL[a:]  # Beim ersten Mal geht noch die Tastatur auf.
        once("anmeldung")
    SESSION.update(stand="?", nr=-1)
def phone_ready():
    prepare()
    if TEIL == "spiele": attempt("Anmeldeseite", typing)
    moving(False); put_on("A.apk"); shell(f"pm clear {PKG}"); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet")
    if TEIL != "seiten": child()
def phone():
    if TEIL == "seiten":
        moving(True); attempt("Kaltstart", starts); shell(f"am force-stop {PKG}"); open_app(); until("Startseite", lambda: find("Profil wechseln"), 60); time.sleep(4); tabs = {n: tab_at(n) for n in ("Start", "Live-TV", "Filme", "Serien", "Suche")}
        def start():
            rest("Startseite ruht"); once("start")
            for _ in range(3): measure("Startseite hinunter", swipe(75, 30))
            for _ in range(3): measure("Startseite hinauf", swipe(35, 80))
        def films():
            measure("Filme öffnen", tapper(tabs["Filme"]), 2); rest("Filme ruhen", 4); once("filme")
            for _ in range(2):
                for _ in range(2): measure("Filme hinunter", swipe(75, 30))
                for _ in range(2): measure("Filme hinauf", swipe(35, 80))
            p = at("Filtern und sortieren", False)
            for _ in range(2): measure("Glasblatt auf", tapper(p), 2); measure("Glasblatt zu", lambda: shell("input keyevent 4") and None, 1.5)
            p = at("Das Boot", False)
            for turn in range(3):
                measure("Film öffnen", tapper(p), 2)
                if not turn: once("film"); memory("Speicher auf der Filmseite")
                measure("Filmseite zu", lambda: shell("input keyevent 4") and None, 1.5)
        def switch():
            for _ in range(2):
                for n in ("Live-TV", "Serien", "Suche", "Start"): measure(f"Reiter {n}", tapper(tabs[n]), 1.5)
        def player():
            tapper(tabs["Filme"])(); time.sleep(2); tapper(at("Das Boot", False))(); tapper(at("Abspielen", False))(); until("Film läuft", playing); time.sleep(6); w, h = size(); middle = (w // 2, h // 4 if h > w else h // 5)
            measure("Film läuft", lambda: time.sleep(5), 0)
            for _ in range(2): measure("Bedienung ein", tapper(middle), 1.5); measure("Bedienung aus", tapper(middle), 1.5); time.sleep(1)
            memory("Speicher beim Film"); shell("input keyevent 127"); time.sleep(1)
        for what, work in (("Start", start), ("Filme", films), ("Reiter", switch), ("Player", player)): attempt(what, work)
        return
    moving(True); shell(f"cmd package compile -m speed -f {PKG}"); shell(f"am force-stop {PKG}"); open_app(); until("Mia schaut", lambda: find("Spielen"), 60); time.sleep(4); tab = tab_at("Spielen")
    if TEIL == "spiele":
        def page():
            first = tab_at("Start")
            for _ in range(2): measure("Kind: Spielen öffnen", tapper(tab), 2); measure("Kind: Start öffnen", tapper(first), 2)
            tapper(tab)(); rest("Kind: Spielen ruht", 4); once("spielen")
            for _ in range(2): measure("Kind: Spielen hinunter", swipe(70, 30)); measure("Kind: Spielen hinauf", swipe(35, 75))
        attempt("Kinderseite", page)
    tapper(tab)(); time.sleep(2)
    def card(title): scroll_to(title); return tapper(at(title))
    games(card)

# --- Fernseher ---

def tv_ready():
    shell("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put global window_animation_scale 0; settings put global transition_animation_scale 0"); moving(False)
    put_on("A.apk"); start_tv(); sign_in_by_phone(); until("Startseite", lambda: find("Jetzt im Fernsehen"), 60)
    if TEIL != "seiten": add_child()
def to(name):
    """In der Leiste auf [name]. Die Tasten kommen am Stück, geschaut wird nur davor und danach: Ein Blick dauert auf dem Emulator Sekunden."""
    def probe():
        f = focus()
        if f.startswith(name): return True
        here = next((i for i, r in enumerate(RAIL) if f.startswith(r)), -1 if f.startswith(PARENTS) else None); there = RAIL.index(name)
        if f: press(*["links"] * 3 if here is None else ["hoch" if here > there else "runter"] * (1 if "Spielen" in RAIL[min(here, there):max(here, there)] else abs(here - there)))
    press("links", "links", "links"); until(f"Leiste auf „{name}“", probe, 90)
def tv():
    if TEIL == "seiten": tv_pages(); return
    shell(f"cmd package compile -m speed -f {PKG}"); moving(False); watch("Mia"); moving(True); cards(); rest("Kind: Spielen ruht", 4); once("spielen")
    for _ in range(3): measure("Kind: Karten nach rechts", keys("rechts rechts"), 1); measure("Kind: Karten nach links", keys("links links"), 1)
    def card(title):
        if title not in focus(): move("rechts", title)
        return keys("ok")
    games(card)
def tv_pages():
    moving(True); attempt("Kaltstart", starts); shell(f"am force-stop {PKG}"); start_tv(); until("Startseite", lambda: find("Jetzt im Fernsehen") or find("Weiterschauen"), 60); time.sleep(5)
    def start():
        # Von der Leiste hinein auf die erste Kachel, immer derselbe Anfang
        to("Start"); press("rechts"); time.sleep(2); rest("Startseite ruht"); once("start")
        for _ in range(3): measure("Startseite hinunter", keys("runter runter runter"), 1); measure("Startseite hinauf", keys("hoch hoch hoch"), 1)
        for _ in range(2): measure("Reihe nach rechts", keys("rechts rechts rechts rechts"), 1); measure("Reihe nach links", keys("links links links"), 1)
    def films():
        to("Filme"); time.sleep(1); measure("Filme öffnen", keys("ok"), 2.5); until("Filme", lambda: find("Alle Filme")); rest("Filme ruhen", 4); once("filme")
        for _ in range(3): measure("Filme hinunter", keys("runter runter runter runter"), 1); measure("Filme hinauf", keys("hoch hoch hoch hoch"), 1)
        for _ in range(2): measure("Filme nach rechts", keys("rechts rechts rechts"), 1); measure("Filme nach links", keys("links links"), 1)
        for turn in range(3):
            measure("Film öffnen", keys("ok"), 2.5)
            if not turn: once("film"); memory("Speicher auf der Filmseite"); measure("Filmseite Tasten", keys("rechts rechts links links"), 1)
            measure("Filmseite zu", keys("zurueck"), 2)
    def rail():
        to("Start"); time.sleep(1)
        for _ in range(3): measure("Leiste", keys("runter hoch runter hoch"), 1)
        for name in ("Live-TV", "Serien", "Suche", "Start"): to(name); time.sleep(.5); measure(f"Seite {name}", keys("ok"), 2)
    def player():
        to("Filme"); press("ok"); until("Filme", lambda: find("Alle Filme")); time.sleep(3); press("rechts", "ok"); until("Knopf", lambda: "bspielen" in focus() or "eiter" in focus()); press("ok"); time.sleep(10)
        measure("Film läuft", lambda: time.sleep(5), 0)
        for _ in range(2): measure("Bedienung ein", keys("ok"), 1.5); measure("Bedienung Tasten", keys("runter rechts rechts links"), 1); measure("Bedienung aus", keys("zurueck"), 1.5); time.sleep(1)
        memory("Speicher beim Film")
    for what, work in (("Start", start), ("Filme", films), ("Leiste", rail), ("Player", player)): attempt(what, work)

def main():
    # Masse wie beim Tablet im Kinderzimmer, siehe test_spiele.py
    if ORT == "tablet": shell("wm size 800x1280"); shell("wm density 213"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); time.sleep(3)
    began = time.time(); (tv_ready if TV else phone_ready)(); print(f"== Eingerichtet in {time.time() - began:.0f} s", flush=True); last = 0
    for nr, stand in enumerate(os.environ["FOLGE"].split()):
        began = time.time()
        if nr and END - began < last * 1.05: print(f"== Nach {nr} Durchgängen ist die Zeit um", flush=True); break
        SESSION.update(stand=stand, nr=nr); put_on(f"{stand}.apk")
        try: (tv if TV else phone)()
        except (SystemExit, Exception) as e:
            GONE.append(f"Durchgang {nr} {stand}: {type(e).__name__} {str(e)[:200]}"); print("!!", GONE[-1], flush=True)
            if "antwortet nicht mehr" in str(e): break
        last = max(last, time.time() - began); print(f"== Durchgang {nr} {stand}: {time.time() - began:.0f} s", flush=True)
    data = dict(ort="sternenreise" if TEIL == "sternenreise" else ORT, teil=TEIL, folge=os.environ["FOLGE"], rows=ALL, gone=GONE + [f"Absturz: {l[:200]}" for l in crashes()])
    json.dump(data, open(f"{OUT}/messung.json", "w"))
    try: messtabelle.report([data])
    finally:
        packed = base64.b64encode(gzip.compress(json.dumps(data).encode(), 9)).decode(); print("==DATEN")
        for i in range(0, len(packed), 8000): print("D:" + packed[i:i + 8000])
        print("==ENDE", flush=True)
    assert any(r["nr"] > 0 for r in ALL), "Kein ganzes Paar gemessen"
main()
