"""Folgt den Sendern im Kinderradio wie die App: höchstens vier Schritte und nur zu Rechnern, die beim Sender stehen."""
import http.client, re, socket, sys
from urllib.parse import urljoin, urlsplit

def erlaubt(host, namen): return any(host == n or n.startswith(".") and host.endswith(n) for n in namen)

fehler = 0
for zeile in open(sys.argv[1], encoding="utf-8"):
    m = re.search(r'Station\("(\w+)", "([^"]+)", "(https?://[^"]+)"', zeile)
    if not m: continue
    url = m[3]; h = re.search(r"hosts = setOf\(([^)]*)\)", zeile)
    namen = {urlsplit(url).hostname} | set(re.findall(r'"([^"]+)"', h[1]) if h else [])
    # Mehrmals, denn manche Sender verteilen ihre Hörer auf viele Rechner.
    for runde in range(3):
        ziel = url; gut = False
        try:
            for schritt in range(5):
                u = urlsplit(ziel); ok = erlaubt(u.hostname, namen)
                c = (http.client.HTTPSConnection if u.scheme == "https" else http.client.HTTPConnection)(u.hostname, u.port, timeout=15)
                c.request("GET", u.path + ("?" + u.query if u.query else ""), headers={"User-Agent": "okhttp/5.1.0", "Icy-MetaData": "1"})
                a = c.getresponse(); print(f"{m[2]}: {u.scheme}://{u.hostname}:{u.port or ''}{u.path} -> {a.status} {a.getheader('Content-Type')} {'' if ok else 'FREMDER RECHNER'}", flush=True)
                if not ok: fehler += 1
                if a.status in (301, 302, 303, 307, 308): ziel = urljoin(ziel, a.getheader("Location")); print("   weiter:", ziel); c.close(); continue
                daten = a.read(120_000); ton = b"\xff\xfb" in daten or b"\xff\xf3" in daten or b"\xff\xf1" in daten or b"ID3" in daten
                print(f"   {len(daten)} Bytes, Ton: {ton}, {a.getheader('icy-name')}, {a.getheader('icy-br')} kbit"); gut = a.status == 200 and ton; c.close(); break
        except (OSError, http.client.HTTPException) as e:
            print("  ", type(e).__name__, e)
            # Antwortet ein Rechner gar nicht, hilft beim Suchen, welche seiner Adressen und Türen offen sind.
            if runde == 0:
                for _, _, _, _, ort in sorted(set(socket.getaddrinfo(u.hostname, None, type=socket.SOCK_STREAM))):
                    for tuer in (80, 443, 8000):
                        try: socket.create_connection((ort[0], tuer), 6).close(); print("   offen", ort[0], tuer)
                        except OSError as f: print("   zu   ", ort[0], tuer, f)
        # Manche Sender lassen Rechenzentren nicht hinein. Das ist kein Fehler der App, aber am Gerät zu prüfen.
        if not gut: print(f"::warning::{m[2]} hat hier nicht geantwortet")
sys.exit(1 if fehler else 0)
