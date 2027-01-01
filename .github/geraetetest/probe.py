"""Vorübergehend: anmelden, auf der Startseite bleiben, danach durch die Seiten."""
from handgriffe import *
def start(): shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.meinplayer/.MainActivity")
install(); start(); until("Vorspann vorbei", lambda: find("Willkommen", False), 60); enter_link(); sign_in()
until("Startseite", greeted, 60); time.sleep(20); shot("p-start"); print("STARTSEITE ÜBERLEBT", flush=True)
for t in ("Live-TV", "Filme", "Serien", "Suche"): tap(t); time.sleep(5); shot("p-" + t)
print("SEITEN ÜBERLEBT", flush=True)
