"""Vorübergehend: wie teuer ist das Malen? Zwei oder mehr Stände der App abwechselnd auf demselben Emulator, mit denselben Handgriffen.
ORT ist handy, tablet oder tv. FOLGE nennt die Stände der Reihe nach, zum Beispiel „A B B A“; A.apk, B.apk liegen daneben."""
import gzip, json, os, statistics as st
ORT = os.environ["ORT"]; TV = ORT == "tv"
if TV:
    from fernsehen import *
else:
    from laden import *
    import laden, wild
    laden.scroll_to = wild.scroll_to
    PKG = "app.meinplayer"
TURNS = int(os.environ.get("RUNDEN", "3")); END = time.time() + 60 * float(os.environ.get("MINUTEN", "85")); ALL = []; SESSION = dict(stand="?", nr=0); RATE = os.sysconf("SC_CLK_TCK")

def qemu():
    """Rechenzeit des ganzen Emulators samt seiner Grafik, in ms."""
    best = 0
    for p in os.listdir("/proc"):
        if p.isdigit():
            try:
                if "qemu-system" in os.readlink(f"/proc/{p}/exe"): f = open(f"/proc/{p}/stat").read().rsplit(")", 1)[1].split(); best = max(best, (int(f[11]) + int(f[12])) * 1000 // RATE)
            except OSError: pass
    return best
def threads(pid):
    """Rechenzeit der App in ms: ganz, Hauptfaden, Malfaden."""
    out = shell(f"cat /proc/{pid}/stat; cat /proc/{pid}/task/*/stat"); rows = [l for l in out.splitlines() if re.match(r"\d+ \(", l)]
    if not rows: return 0, 0, 0
    ms = lambda l: sum(map(int, l.rsplit(")", 1)[1].split()[11:13])) * 10
    return ms(rows[0]), sum(ms(l) for l in rows[1:] if l.startswith(f"{pid} (")), sum(ms(l) for l in rows[1:] if "(RenderThread)" in l)
def frames(text, since):
    """Alle Bilder mit ihren Zeiten in ms: Hauptfaden, davon Malbefehle aufnehmen, Malfaden, Grafik, ganz."""
    out = {}; head = None
    for l in text.splitlines():
        if l.startswith("Flags,"): head = [h for h in l.strip().split(",") if h]; continue
        if head and re.match(r"\d+,", l):
            v = dict(zip(head, map(int, l.strip().strip(",").split(","))))
            if v["IntendedVsync"] < since or v["FrameCompleted"] >= 1 << 62: continue
            t = lambda a, b: round((v[b] - v[a]) / 1e6, 2) if 0 < v.get(a, 0) < 1 << 62 and 0 < v.get(b, 0) < 1 << 62 else None
            out[v["IntendedVsync"]] = (t("HandleInputStart", "SyncQueued"), t("DrawStart", "SyncQueued"), t("SyncStart", "SwapBuffers"), t("SwapBuffers", "GpuCompleted"), t("IntendedVsync", "FrameCompleted"))
        elif l.startswith("---"): head = head if "PROFILEDATA" in l else None
    return list(out.values())
def pid(): return shell(f"pidof {PKG}").split()[0]
def measure(name, act, settle=1.5, fresh=False):
    """Ein Handgriff: davor auf null stellen, danach ablesen."""
    p = None if fresh else pid(); shell(f"dumpsys gfxinfo {PKG} reset > /dev/null"); since = int(float(shell("cat /proc/uptime").split()[0]) * 1e9)
    a = (0, 0, 0) if fresh else threads(p); q = qemu(); t = time.time(); extra = act(); time.sleep(settle); wall = time.time() - t; q = qemu() - q
    b = threads(pid()); text = shell(f"dumpsys gfxinfo {PKG} framestats"); got = frames(text, since)
    pick = lambda what: next((int(m) for m in re.findall(what + r":?\s+(\d+)", text)), None)
    row = dict(SESSION, name=name, n=pick("Total frames rendered"), jank=pick(r"Janky frames"), p50=pick("50th percentile"), p90=pick("90th percentile"), p99=pick("99th percentile"), g50=pick("50th gpu percentile"), g90=pick("90th gpu percentile"),
               app=b[0] - a[0], ui=b[1] - a[1], rt=b[2] - a[2], qemu=q, wall=round(wall, 2), extra=extra, f=got)
    ALL.append(row); return row
def swipe(a, b, ms=250):
    w, h = size(); return lambda: shell(f"input swipe {w // 2} {h * a // 100} {w // 2} {h * b // 100} {ms}") and None
def size():
    m = re.findall(r"cur=(\d+)x(\d+)", shell("dumpsys window displays")); return tuple(map(int, m[0]))
def calm(name, secs=8): time.sleep(4); measure(name, lambda: time.sleep(secs), 0)
def centre(n): x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); return (x1 + x2) // 2, (y1 + y2) // 2
def at(text, exact=True): p = centre(until(f"„{text}“", lambda: find(text, exact))); time.sleep(1); return p
def tab_at(name): hits = until(f"Reiter {name}", lambda: [n for n in screen() if name in (n.get("text"), n.get("content-desc"))]); return centre(max(hits, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1])))
def tapper(p): return lambda: shell(f"input tap {p[0]} {p[1]}") and None
def attempt(what, work):
    try: work()
    except (SystemExit, Exception) as e:
        print(f"!! {SESSION} {what}: {type(e).__name__} {str(e)[:300]}", flush=True)
        if "antwortet nicht mehr" in str(e): raise
        shell("input keyevent 4")
def cold(activity, look):
    for _ in range(3):
        shell(f"am force-stop {PKG}"); time.sleep(3)
        def go(): return int(next(iter(re.findall(r"TotalTime: (\d+)", shell(f"am start -W -n {PKG}/app.meinplayer.{activity}"))), 0))
        measure("Kaltstart", go, 9, fresh=True)
    until("Startseite", look, 60); time.sleep(6)

def typing():
    """Im Feld auf der Anmeldeseite tippen und wieder löschen."""
    tap_node(next(n for n in screen() if n.get("class") == "android.widget.EditText")); time.sleep(4)
    for _ in range(3): measure("Anmeldung tippen", lambda: shell("input text abcdefgh") and None, 1); measure("Anmeldung löschen", lambda: shell("input keyevent 67 67 67 67 67 67 67 67") and None, 1)
    shell("input keyevent 111"); time.sleep(2)
    # Quer schob die Tastatur die Seite hoch, und der Anfang mit „Willkommen“ ist weg.
    w, h = size(); [shell(f"input swipe {w // 2} {h * 30 // 100} {w // 2} {h * 80 // 100} 300") for _ in range(3)]; time.sleep(1)
def memory(): print("SPEICHER", SESSION, " ".join(re.findall(r"(?m)^\s*(Graphics:\s+\d+|TOTAL PSS:\s+\d+|TOTAL:\s+\d+)", shell(f"dumpsys meminfo {PKG}"))), flush=True)
def phone():
    # Während der Einrichtung ohne Animationen, gemessen wird mit.
    prepare(); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); typing(); enter_link(); sign_in(); signed_in("Angemeldet"); time.sleep(8)
    shell("settings put global animator_duration_scale 1"); cold("MainActivity", lambda: find("Profil wechseln")); tabs = {n: tab_at(n) for n in ("Start", "Live-TV", "Filme", "Serien", "Suche")}; print(tabs, flush=True)
    for turn in range(TURNS):
        def start():
            tapper(tabs["Start"])(); calm("Startseite ruht"); 
            if turn == 0 and SESSION["nr"] < 3: shot(f"{SESSION['stand']}-start")
            for _ in range(3): measure("Startseite hinunter", swipe(75, 30))
            for _ in range(3): measure("Startseite hinauf", swipe(35, 80))
        def films():
            measure("Reiter Filme", tapper(tabs["Filme"]), 2); calm("Filme ruhen", 5)
            for _ in range(2): measure("Filme hinunter", swipe(75, 30))
            for _ in range(2): measure("Filme hinauf", swipe(35, 80))
            p = at("Filtern und sortieren", False)
            for _ in range(3): measure("Glasblatt auf", tapper(p), 2); measure("Glasblatt zu", lambda: shell("input keyevent 4") and None, 2)
            p = at("Das Boot", False); measure("Film öffnen", tapper(p), 2.5); calm("Filmseite ruht", 5); memory()
            if turn == 0 and SESSION["nr"] < 3: shot(f"{SESSION['stand']}-film")
            for _ in range(2): measure("Filmseite hinunter", swipe(75, 30)); measure("Filmseite hinauf", swipe(35, 80))
            measure("Filmseite zu", lambda: shell("input keyevent 4") and None, 2)
        def switch():
            for n in ("Start", "Live-TV", "Filme", "Serien", "Filme", "Start"): measure("Reiter wechseln", tapper(tabs[n]), 1.5)
        for what, work in (("Start", start), ("Filme", films), ("Reiter", switch)): attempt(what, work)
    def player():
        tapper(tabs["Filme"])(); tapper(at("Das Boot", False))(); tapper(at("Abspielen", False))(); until("Film läuft", playing); time.sleep(8); w, h = size(); middle = (w // 2, h // 4) if h > w else (w // 2, h // 5)
        measure("Film läuft, ohne Bedienung", lambda: time.sleep(6), 0)
        for _ in range(4): measure("Bedienung ein", tapper(middle), 1.5); measure("Bedienung bleibt kurz", lambda: time.sleep(1), 0); measure("Bedienung aus", tapper(middle), 1.5)
        if SESSION["nr"] < 3: tapper(middle)(); time.sleep(1); shot(f"{SESSION['stand']}-player")
        shell("input keyevent 127"); time.sleep(2); shell("input keyevent 4"); time.sleep(2)
    attempt("Player", player); shell(f"am force-stop {PKG}"); time.sleep(1); open_app(); time.sleep(8)
    def kid():
        shell("settings put global animator_duration_scale 0"); child(); shell("settings put global animator_duration_scale 1"); time.sleep(3); tabs = {n: tab_at(n) for n in ("Start", "Spielen")}
        for turn in range(TURNS):
            measure("Kind: Reiter Start", tapper(tabs["Start"]), 2); measure("Kind: Reiter Spielen", tapper(tabs["Spielen"]), 2); calm("Kind: Spielen ruht", 5)
            if turn == 0 and SESSION["nr"] < 3: shot(f"{SESSION['stand']}-spielen")
            measure("Kind: Spielen hinunter", swipe(70, 30)); measure("Kind: Spielen hinauf", swipe(35, 75))
        if turn == 0 and SESSION["nr"] < 3: away(f"{SESSION['stand']}-zurueck", "MainActivity")
    attempt("Kind", kid)

def keys(name, gap=0.15, longpress=False): return lambda: shell("; ".join(f"input keyevent {'--longpress ' if longpress else ''}{KEYS[n]}; sleep {gap}" for n in name.split())) and None
def tv():
    shell("settings put global hide_error_dialogs 1; settings put global animator_duration_scale 0"); start_tv(); sign_in_by_phone(); until("Startseite", lambda: find("Jetzt im Fernsehen"), 60); time.sleep(10)
    shell("settings put global animator_duration_scale 1"); cold("tv.TvActivity", lambda: find("Jetzt im Fernsehen"))
    for turn in range(TURNS):
        def start():
            calm("Startseite ruht")
            if turn == 0 and SESSION["nr"] < 3: shot(f"{SESSION['stand']}-start")
            for _ in range(2): measure("Reihe nach rechts", keys("rechts rechts rechts rechts"), 1); measure("Reihe nach links", keys("links links links"), 1)
            for _ in range(2): measure("Reihen hinunter", keys("runter runter runter"), 1); measure("Reihen hinauf", keys("hoch hoch hoch"), 1)
        def films():
            on_rail(("Ich",)); move("runter", "Filme"); time.sleep(1); measure("Filme öffnen", keys("ok"), 2.5); until("Filme", lambda: find("Alle Filme")); time.sleep(1); calm("Filme ruhen", 5)
            for _ in range(2): measure("Filme hinunter", keys("runter runter runter runter"), 1); measure("Filme hinauf", keys("hoch hoch hoch hoch"), 1)
            for _ in range(2): measure("Filme nach rechts", keys("rechts rechts rechts"), 1); measure("Filme nach links", keys("links links"), 1)
            for _ in range(2): measure("Glasfenster auf", keys("ok", longpress=True), 2); measure("Glasfenster hinunter", keys("runter"), 1); measure("Glasfenster zu", keys("zurueck"), 2)
            measure("Film öffnen", keys("ok"), 2.5); calm("Filmseite ruht", 5); memory()
            if turn == 0 and SESSION["nr"] < 3: shot(f"{SESSION['stand']}-film")
            if turn == 0 and SESSION["nr"] < 3: away(f"{SESSION['stand']}-zurueck", "tv.TvActivity")
            measure("Filmseite Tasten", keys("rechts rechts links links"), 1); measure("Filmseite hinunter", keys("runter rechts rechts"), 1); measure("Filmseite hinauf", keys("hoch"), 1); measure("Filmseite zu", keys("zurueck"), 2)
        def rail():
            on_rail(("Ich",)); time.sleep(1)
            for _ in range(2): measure("Leiste", keys("runter hoch runter hoch"), 1)
            move("hoch", "Start") if "Start" not in focus() else None; measure("Seite Start", keys("ok"), 2.5)
        for what, work in (("Start", start), ("Filme", films), ("Leiste", rail)): attempt(what, work)
    def player():
        on_rail(("Ich",)); move("runter", "Filme"); press("ok"); until("Filme", lambda: find("Alle Filme")); time.sleep(4); press("rechts", "ok"); until("Knopf", lambda: "bspielen" in focus() or "eiter" in focus()); press("ok"); time.sleep(14)
        measure("Film läuft, ohne Bedienung", lambda: time.sleep(6), 0)
        for _ in range(3): measure("Bedienung ein", keys("ok"), 1.5); measure("Bedienung Tasten", keys("runter rechts rechts links"), 1); measure("Bedienung aus", keys("zurueck"), 1.5); time.sleep(1); (press("play") if _ == 0 else None)
    attempt("Player", player)

def away(name, activity):
    """Weglegen, Speicher freigeben, wiederkommen: Die Grafik hat alle Ebenen verloren und muss sie neu malen."""
    shell("input keyevent 3"); time.sleep(3); shell(f"am send-trim-memory {PKG} COMPLETE"); time.sleep(3); shell(f"am start -n {PKG}/app.meinplayer.{activity}"); time.sleep(6); shot(name)
def same():
    """Die Fotos von B und C, Bildpunkt für Bildpunkt. Uhr und Symbole oben zählen nicht."""
    for f in sorted(os.listdir(OUT)):
        if not re.match(r"B-.*\.png", f) or not os.path.exists(f"{OUT}/C{f[1:]}"): continue
        raw = [subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{x}{f[1:]}", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True).stdout for x in "BC"]
        w = int.from_bytes(open(f"{OUT}/{f}", "rb").read(20)[16:20], "big"); skip = 0 if TV else w * 3 * 90
        d = [abs(a - b) for a, b in zip(raw[0][skip:], raw[1][skip:])]; worst = max(range(len(d)), key=d.__getitem__) // 3
        print(f"GLEICH {f[2:]}: grösster Abstand {max(d)} bei {worst % w},{(worst + skip // 3) // w}; über 2: {sum(x > 2 for x in d) / len(d):.5%}, über 0: {sum(x > 0 for x in d) / len(d):.3%}", flush=True)
def report():
    """Je Handgriff und Durchgang der Mittelwert, dann je Stand der Median und die Spanne der Durchgänge."""
    q = lambda v, p: round(sorted(v)[min(len(v) - 1, int(p * len(v)))], 1) if v else None
    for name in dict.fromkeys(r["name"] for r in ALL):
        for s in sorted({r["stand"] for r in ALL}):
            runs = {}
            for r in ALL:
                if r["name"] == name and r["stand"] == s: runs.setdefault(r["nr"], []).append(r)
            if not runs: continue
            line = []
            for k in ("n", "app", "ui", "rt", "qemu", "p50", "p90"):
                v = [st.mean(x[k] or 0 for x in rs) for rs in runs.values()]; line.append(f"{k} {st.median(v):.0f} [{min(v):.0f}-{max(v):.0f}]")
            f = [x for rs in runs.values() for r in rs for x in r["f"]]
            for i, k in enumerate(("UI", "aufnehmen", "Malfaden", "GPU", "ganz")): v = [x[i] for x in f if x[i] is not None]; line.append(f"{k} {q(v, .5)}/{q(v, .9)}/{q(v, .99)}")
            print(f"{name:28} {s} x{len(runs)}  " + "  ".join(line), flush=True)
def main():
    # Masse wie beim Tablet im Kinderzimmer, siehe test_spiele.py
    if ORT == "tablet": shell("wm size 800x1280"); shell("wm density 213"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); time.sleep(3)
    for nr, stand in enumerate(os.environ["FOLGE"].split()):
        spent = time.time()
        if nr and END - time.time() < last * 1.15: print("Die Zeit reicht nicht für noch einen Durchgang", flush=True); break
        SESSION.update(stand=stand, nr=nr); adb("uninstall", PKG); put_on(f"{stand}.apk"); print("Übersetzt:", shell(f"cmd package compile -m speed -f {PKG}").strip(), flush=True)
        try: tv() if TV else phone()
        except (SystemExit, Exception) as e:
            print(f"!! Durchgang {nr} {stand}: {type(e).__name__} {str(e)[:300]}", flush=True)
            if "antwortet nicht mehr" in str(e): break
        last = time.time() - spent; print(f"== Durchgang {nr} {stand}: {last:.0f} s", flush=True)
    same(); report(); data = base64.b64encode(gzip.compress(json.dumps(ALL).encode(), 9)).decode(); print("==DATEN")
    for i in range(0, len(data), 8000): print("D:" + data[i:i + 8000])
    print("==ENDE", flush=True)
main()
