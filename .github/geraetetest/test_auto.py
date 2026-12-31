"""MeinPlayer Auto neben MeinPlayer, zwei echte Apps auf einem Handy und eine zweite Anzeige wie im Auto: Folgen, Film, Sender, und nie zwei Verbindungen. Aufruf wie test.py; ZUERST=auto installiert in der anderen Reihenfolge."""
from autoanzeige import *
import atexit

SIZE = os.path.getsize(os.path.join(os.path.dirname(LOG), "movie.mkv")); FAR = 515  # auf dem Balken bei rund 70 %

@atexit.register
def story(): print("BERICHT DER AUTO-APP", *[l.split("\t")[-1] for l in report()], sep="\n")

prepare()
# Abends sind Sender für Kinder zu, darum ist es auf diesem Handy immer Vormittag.
hour = int(time.strftime("%H", time.gmtime())); ahead = 9 - hour if 9 - hour >= -12 else 33 - hour
shell(f"settings put global auto_time_zone 0; cmd alarm set-timezone Etc/GMT{-ahead:+d}"); print("Uhr am Handy:", shell("date").strip()); assert 8 <= int(shell("date +%H")) <= 11, "Die Uhr liess sich nicht stellen"

# Beide Reihenfolgen. Die Haupt-App war dabei noch nie offen.
def phone_page(): shell(f"am start -n {CAR}/.PhoneActivity")
if os.environ.get("ZUERST") == "auto":
    print(adb("install", "-r", "MeinPlayer-Auto.apk")); phone_page()
    until("Ohne MeinPlayer sagt sie das", lambda: find("MeinPlayer ist auf diesem Handy nicht installiert.")); shot("au-0-fehlt"); print(adb("install", "-r", APK))
else: print(adb("install", "-r", APK)); print(adb("install", "-r", "MeinPlayer-Auto.apk")); phone_page()
until("Die beiden finden sich", lambda: find("MeinPlayer gefunden."), 60); until("Noch nicht angemeldet", lambda: find("Melde dich am Handy in MeinPlayer an.")); shot("au-1-handy")
both = [re.findall(r"versionName=(\S+)", shell(f"dumpsys package {a} | grep versionName"))[0] for a in ("app.meinplayer", CAR)]; print("Versionen", both); assert both[0] == both[1]
assert "android.permission.INTERNET" not in shell(f"dumpsys package {CAR}"), "Die Auto-App darf nicht ins Internet"

# Am Handy: anmelden, ein Kinderprofil, eine Folge laden
server("serien?an"); open_app(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in(); signed_in("Angemeldet")
def adult():
    shell("am force-stop app.meinplayer"); open_app(); tap("Profil wechseln"); until("Wer schaut?", lambda: find("Wer schaut?")); time.sleep(1); tap("Ich"); pin("2580"); until("Wieder erwachsen", lambda: find("Live-TV") and not find("Spielen"))
child(); adult()
tab("Serien"); tap("Bergdorf"); scroll_to("Folge 1 herunterladen"); tap("Folge 1 herunterladen")
if SDK >= 33: allow()
until("Die Folge ist ganz da", done, 180); assert requests("/series/anna/geheim/701.mkv"); shot("au-2-geladen")

# Während ein Download läuft, startet im Auto ein Sender: Der Download macht Platz.
server(f"bremse?rate={SIZE // 150}&cut=0"); open_app(); order("Lola rennt"); shell("input keyevent 3"); dock()
visit("Senderliste", (LIVE, AT_LIVE)); picture("au-3-sender"); assert open_streams(), "Der Download lief gar nicht mehr"
now = Since(); touch(ROWS[0]); runs(now, "Sender neben einem Download"); assert now.asked("Film abgebrochen"); picture("au-4-sender-laeuft"); single()
held = files(); time.sleep(6); assert files() == held, "Es wird neben dem Schauen geladen"
server("bremse?rate=0&cut=0"); controls(QUIT); wait("Beendet: still", lambda: not loud()); wait("Danach lädt er fertig", lambda: len(done()) == 2, 240); wait("Download zu", lambda: not open_streams()); single()
# Weg damit: Sonst stünde bei den Filmen zuerst dieser, und der käme vom Handy.
open_app(); downloads(); tap("Lola rennt löschen"); wait("Der Film ist gelöscht", lambda: len(done()) == 1, 60); shell("input -d 0 keyevent 3")

# Unterwegs ohne Netz: die geladene Folge
flight(True); shell(f"am force-stop {CAR}"); time.sleep(3); now = Since()
visit("Auf dem Handy", (PHONE, AT_ROWS), (POSTER, AT_SAVED)); touch(ROWS[1]); runs(now, "Geladene Folge", phone=True); picture("au-5-folge-ohne-netz")
controls(PAUSE); wait("Pause: still", lambda: not loud()); picture("au-6-pause"); quiet("Pause bleibt Pause", 5, ("es tönt", loud)); touch(PAUSE); wait("Weiter: Ton", loud)
controls(QUIT); wait("Beendet: still", lambda: not loud()); assert not now.asked("STREAM|GET"), "Ohne Netz kam doch eine Anfrage"
flight(False)
# Das WLAN der Emulatoren fällt gern aus, ihr Mobilnetz nicht. Gefragt wird im Mobilnetz nichts: Jeder Start unten ist genau ein Tipp.
shell("svc wifi disable"); time.sleep(6)

# Eine Folge streamen, weit springen, zu Ende schauen. Die nächste kommt nur mit einem Tipp.
visit("Serie", (SERIES, AT_ROWS), (POSTER, AT_EPISODES)); picture("au-7-serie")
now = Since(); touch(ROWS[2]); runs(now, "Gestreamte Folge"); assert now.asked("/series/anna/geheim/702.mkv"); picture("au-8-folge")
def jump(kind):
    """Springt über den Balken und schaut beim Anbieter nach, ob er dort weitergesendet hat. Die Sprungmarken am Ende der Datei zählen nicht."""
    before = Since(); controls((FAR, BAR))
    wait(f"{kind}: weit gesprungen", lambda: [l for l in before.asked(f"/{kind}/") if (m := re.search(r"bytes=(\d+)-", l)) and 0.55 < int(m[1]) / SIZE < 0.9], 20)
    time.sleep(8); wait("Nach dem Sprung: Ton", loud); wait("Nach dem Sprung: Bild", moving); assert len(open_streams()) <= 1; single()
jump("series"); picture("au-9-gesprungen")
controls((685, BAR)); wait("Folge zu Ende", lambda: now.said("Zu Ende gesehen"), 40); wait("Seite am Ende", lambda: seen(*AT_END)); picture("au-10-zu-ende"); over("Am Ende"); now = Since()
quiet("Ohne Tipp beginnt nichts", 15, ("die nächste Folge läuft", loud), ("der Anbieter wird gefragt", now.streams))
touch(NEXT_ONE); runs(now, "Nächste Folge nach dem Tipp"); assert now.asked("/series/anna/geheim/703.mkv")
controls(QUIT); over("Beendet"); single()

# Zu Hause schaut jemand über denselben Zugang: Die App fragt, statt ihn hinauszuwerfen. Die eigene Verbindung von eben zählt noch zwölf Sekunden als eigene.
time.sleep(13); busy("anna"); visit("Serie, während jemand schaut", (SERIES, AT_ROWS), (POSTER, AT_EPISODES)); now = Since(); touch(ROWS[2])
wait("Belegt", lambda: now.said("Geht nicht: der Zugang ist belegt")); picture("au-10b-belegt"); assert not now.asked("GET /series/"), "Trotzdem verbunden"; busy()

# Ein Film. Dann startet am Handy ein Sender: Im Auto ist Schluss, und umgekehrt.
visit("Film", (FILMS, AT_ROWS), (POSTER, AT_FILM)); picture("au-11-film")
now = Since(); touch(PLAY); runs(now, "Film"); assert now.asked("GET /movie/"); jump("movie"); picture("au-12-film-laeuft")
now = Since(); open_app(); tab("Live-TV"); tap("Das Erste"); time.sleep(2)
if not playing() and find("Live ansehen"): tap("Live ansehen")
until("Am Handy läuft der Sender", playing); wait("Im Auto ist es still", lambda: not loud()); wait("Die Auto-App weiss warum", lambda: now.said("Geht nicht: am Handy läuft etwas anderes")); wait("Nur der Sender ist offen", lambda: len(open_streams()) == 1 and "live" in open_streams()[0]); picture("au-13-handy-uebernimmt"); single()
Car.dark = False; visit("Sender statt Handy", (LIVE, AT_LIVE)); Car.dark = True; now = Since(); touch(ROWS[0]); runs(now, "Das Auto übernimmt"); assert not playing() and not loud("app.meinplayer"), "Das Handy spielt weiter"; single(); shell("input -d 0 keyevent 3")

# Sender umschalten: einmal, dann viermal schnell. Zuerst „Alle Sender“, unter „Meine Sender“ steht erst einer.
visit("Alle Sender", (LIVE, AT_LIVE)); touch((130, 233)); time.sleep(3); picture("au-14-alle-sender")
now = Since(); touch(ROWS[0]); runs(now, "Erster Sender"); first = now.asked("GET /live/")[-1].split()[2]
now = Since(); controls(FORWARD); runs(now, "Umgeschaltet"); second = now.asked("GET /live/")[-1].split()[2]; assert second != first, f"Immer noch {first}"; single()
now = Since(); controls(*[FORWARD] * 4); time.sleep(4); runs(now, "Viermal schnell umgeschaltet"); print("Dafür geöffnet:", *now.streams(), sep="\n"); assert now.asked("GET /live/")[-1].split()[2] not in (first, second); single(); picture("au-15-umgeschaltet")

# Das Handy schläft tief ein, die Seite im Auto bleibt offen.
shell("dumpsys battery unplug"); print(shell("dumpsys deviceidle force-idle").strip()); now = Since(); time.sleep(40)
wait("Im Ruhezustand tönt es weiter", lambda: loud() and len(open_streams()) == 1, 10); wait("Auch im Ruhezustand bewegt sich das Bild", moving); print("Im Ruhezustand neu geöffnet:", *now.streams()); shell("dumpsys deviceidle unforce; dumpsys battery reset")

# Die Haupt-App stürzt mitten im Schauen ab: still, wieder verbunden, und nichts läuft von selbst an.
old = pid(); now = Since(); shell(f"su 0 kill -9 {old}"); over("Haupt-App weg"); wait("Haupt-App wieder da", lambda: pid() not in ("", old), 30)
quiet("Danach läuft nichts von selbst", 12, ("es tönt", loud), ("der Anbieter wird gefragt", now.streams)); wait("Startseite im Auto", lambda: seen(*AT_START), 45); picture("au-16-nach-absturz")
touch(LIVE); wait("Senderliste", lambda: seen(*AT_LIVE)); now = Since(); touch(ROWS[0]); runs(now, "Nach dem Absturz"); single()

# Etwas anderes liegt über der Seite: sofort still. Kommt sie zurück, läuft nichts von selbst.
now = Since(); print(shell(f"am start --display {Car.number} -f 0x18000000 -n com.android.settings/.Settings").strip())
over("Seite verdeckt", 5); assert now.said("Angehalten"); picture("au-17-verdeckt"); page(); wait("Wieder die Startseite", lambda: seen(*AT_START), 45); quiet("Zurück auf der Seite läuft nichts", 8, ("es tönt", loud), ("der Anbieter wird gefragt", now.streams))

# Kinderprofil: hinein im Auto, hinaus nur am Handy. Zu sehen ist nur, was die Eltern freigaben.
visit("Wer schaut?", (FACE, AT_WHO)); picture("au-18-wer"); touch(KID); time.sleep(4)
def is_child(): open_app(); time.sleep(3); return find("Spielen")
until("Auch das Handy ist im Kinderprofil", is_child, 60); shell("input -d 0 keyevent 3")
now = Since(); visit("Film im Kinderprofil", (FILMS, AT_ROWS), (POSTER, AT_FILM)); picture("au-19-kind-film"); touch(PLAY); runs(now, "Kinderfilm"); controls(QUIT); over("Kinderfilm beendet")
visit("Sender im Kinderprofil", (LIVE, AT_LIVE)); picture("au-20-kind-sender"); touch(ROWS[0]); wait("KiKA gestartet", lambda: now.said("Sender gestartet"), 40); wait("KiKA: Ton", loud); controls(QUIT); over("KiKA beendet")
asked = {l.split()[2].split("/")[-1] for l in now.asked("GET /(live|movie|series)/")}; print("Im Kinderprofil gefragt:", asked); assert asked and asked <= {"50.mkv", "150.ts", "151.ts"}, "Das Kind bekam etwas, das nicht freigegeben ist"
fresh(); touch(FACE); time.sleep(3); picture("au-21-kind-wer"); touch(KID); time.sleep(4); until("Hinaus geht es im Auto nicht", is_child, 60); shell("input -d 0 keyevent 3")

# Das Auto wird getrennt: Die Seite verschwindet mit der Anzeige, und das Handy bleibt still.
visit("Sender vor dem Trennen", (LIVE, AT_LIVE)); now = Since(); touch(ROWS[0]); wait("Sender läuft", lambda: now.said("Ton läuft") and loud(), 40)
now = Since(); undock(); over("Auto getrennt", 5); quiet("Ohne Auto bleibt es still", 10, ("es tönt", loud), ("der Anbieter wird gefragt", now.streams)); shot("au-22-getrennt")

# Zum Schluss: nie zwei Verbindungen, keine Fernbedienung am Film, und die Auto-App kennt keine Zugangsdaten.
single(); print("Knapp hintereinander:", *[l for l in server_log() if " kam " in l], sep="\n")
assert f"package={CAR}" not in shell("dumpsys media_session"), "Die Auto-App lässt sich von aussen starten"
own = "\n".join(report()) + adb("logcat", "-d", f"--uid={uid(CAR)}"); assert len(own) > 500; assert not [w for w in ("anna", "geheim", "10.0.2.2") if w in own], "Zugangsdaten in der Auto-App"
print("ALLES OK")
