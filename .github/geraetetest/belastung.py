"""Belastungsprobe: Was die App im Alltag über Wochen erlebt, in ein paar Minuten. Kein Absturz, kein Hänger, kein Speicherleck erlaubt."""
from handgriffe import *

def memory(app):
    """Belegter Speicher in MB, None ohne laufende App."""
    m = re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", shell(f"dumpsys meminfo {app}"))
    return int(m[1]) // 1024 if m else None

def failures(app):
    bad = [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if app in l]
    bad += [l for l in adb("logcat", "-d", "-b", "events").splitlines() if "am_anr" in l and app in l]
    return bad

def healthy(app, what):
    bad = failures(app)
    if bad:
        shot("fehler")
        print("\n".join(adb("logcat", "-d", "-b", "crash").splitlines()[-80:]))
        print("\n".join(adb("logcat", "-d", "-s", "ActivityManager:E").splitlines()[-60:]))
        # Wo der Hauptfaden stand, als die App nicht antwortete: Ohne das bleibt offen, ob sie hing oder Android.
        if any("am_anr" in l for l in bad): print(*[m[:4000] for m in re.findall(r'(?s)"main".*?(?=\n\n|\Z)', shell("su 0 sh -c 'cat $(ls -t /data/anr/* | head -1)'"))[:1]])
        raise SystemExit(f"FEHLT: stabil bei: {what}\n" + "\n".join(bad[:10]))
    print("ok  ", what, f"({memory(app)} MB)", flush=True)

# Monkey läuft über Fehler hinweg weiter, auch über die fremder Apps. Unsere sucht healthy() danach im Protokoll.
def monkey(app, seed, events, tv):
    mix = "--pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-nav 50 --pct-majornav 38 --pct-appswitch 2 --pct-anyevent 0" if tv else \
          "--pct-touch 52 --pct-motion 22 --pct-trackball 0 --pct-nav 6 --pct-majornav 8 --pct-appswitch 2 --pct-anyevent 0"
    # Die Systemtasten bleiben draussen: Sie prüfen Android und nicht die App.
    category = "-c android.intent.category.LEANBACK_LAUNCHER" if tv else "-c android.intent.category.LAUNCHER"
    r = subprocess.run(["adb", "shell", f"monkey -p {app} {category} -s {seed} {mix} --pct-syskeys 0 --ignore-crashes --ignore-timeouts --ignore-security-exceptions --throttle 40 -v {events}"], capture_output=True, timeout=400)
    out = r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")
    if "Monkey finished" not in out: print("\n".join(out.splitlines()[-40:]))
    healthy(app, f"{events} zufällige Eingaben, Reihe {seed}")
    if "Monkey finished" not in out: raise SystemExit(f"FEHLT: Belastungsprobe {seed} lief nicht zu Ende")

def endurance(app, activity, tv=False):
    def back(): shell(f"am start -n {app}/{activity}"); time.sleep(1.2)
    def alive(): return shell(f"pidof {app}").strip()
    # Android 8 kennt das Ereignis-Protokoll ohne Grösse nur kurz.
    adb("logcat", "-G", "8M"); healthy(app, "Belastungsprobe beginnt")
    for _ in range(12): shell("input keyevent 3"); time.sleep(0.4); back()
    healthy(app, "12-mal weg und wieder da")
    if not tv:
        shell("settings put system accelerometer_rotation 0")
        for i in range(12): shell(f"settings put system user_rotation {i % 4}"); time.sleep(0.8)
        shell("settings put system user_rotation 0"); healthy(app, "12-mal gedreht")
    # Android beendet Apps im Hintergrund, wenn der Speicher knapp wird. Beim Zurückkommen muss alles wieder da sein.
    for _ in range(4):
        shell("input keyevent 3"); time.sleep(1.5); shell(f"am send-trim-memory {app} COMPLETE"); shell(f"am kill {app}"); time.sleep(0.5); back(); time.sleep(2)
    if not alive(): raise SystemExit("FEHLT: App läuft nach dem Aufräumen durch Android wieder")
    healthy(app, "4-mal von Android beendet")
    for _ in range(3): shell("svc wifi disable; svc data disable"); time.sleep(4); shell("svc wifi enable; svc data enable"); time.sleep(5)
    healthy(app, "3-mal ohne Netz")
    start = memory(app)
    for seed in (11, 22, 33, 44, 55, 66): monkey(app, seed, 2500, tv); back()
    shell("input keyevent 3"); time.sleep(2); shell(f"am send-trim-memory {app} COMPLETE"); time.sleep(6)
    end = memory(app)
    print(f"Speicher vorher {start} MB, nachher im Hintergrund {end} MB")
    if end and end > 600: raise SystemExit(f"FEHLT: Speicher bleibt klein ({end} MB)")
    back(); time.sleep(3); healthy(app, "Am Ende startet sie noch"); shot("belastung")
    if not alive(): raise SystemExit("FEHLT: App läuft am Ende noch")
