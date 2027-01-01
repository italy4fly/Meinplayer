"""Vorübergehend: dieselben Seiten immer wieder, bis die Zeit um ist oder der Emulator stirbt."""
from test_spiele import *
def alive():
    try: return open(f"/proc/{os.environ['EMULATOR']}/stat").read().rsplit(")", 1)[1].split()[0] != "Z"
    except OSError: return False
end = time.time() + 60 * float(os.environ["MINUTEN"]); began = time.time(); rounds = 0; rng = random.Random(); where = "Anmelden"
def over(): print(f"ZAEHLUNG TOT nach {(time.time() - began) / 60:.1f} Minuten, {rounds} Runden, bei: {where}", flush=True); sys.exit(1)
def go(what, act):
    global where
    where = what
    try: act()
    except (SystemExit, Exception) as e:
        if not alive(): over()
        print(f"Runde {rounds}, {what}: {type(e).__name__} {str(e)[:200]}", flush=True)
    if not alive(): over()
go("Anmelden", begin)
while time.time() < end:
    rounds += 1
    go("App neu, Seite Spielen", to_cards)
    for t in ("Heldenkino", "Würfelwelt"):
        go(f"{t} öffnen", lambda: enter(t, rounds % 2 == 0)); go(f"{t} wild", lambda: [shell(script(t, events(rng, *size()))) for _ in range(3)]); go(f"{t} zu", lambda: (shell("input keyevent 4"), time.sleep(1.5), None if outside() else to_cards()))
    for t in ("Start", "Filme", "Serien", "Suche", "Spielen"):
        n = None
        def page():
            m = find(t); m is not None and tap_node(m); time.sleep(1); w, h = size()
            for a, b in ((70, 30), (30, 70)): shell(f"input swipe {w // 2} {h * a // 100} {w // 2} {h * b // 100} 250")
        go(f"Seite {t}", page)
    # Schnell hin und her: Jedes Mal entstehen Fläche und Programme der Grafik neu.
    go("App zu und auf", lambda: [(shell(f"am force-stop {PKG}"), open_app(), time.sleep(5)) for _ in range(4)])
    print(f"Runde {rounds} nach {(time.time() - began) / 60:.1f} Minuten", flush=True)
print(f"ZAEHLUNG LEBT nach {(time.time() - began) / 60:.1f} Minuten, {rounds} Runden", flush=True)
