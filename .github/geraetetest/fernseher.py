"""Ein nachgebauter Samsung-Fernseher und ein Google TV. Alles, was ankommt, steht danach im Protokoll.
Die Nachrichten von Google TV kommen aus der Definition, die auch Home Assistant benutzt."""
import asyncio, hashlib, json, os, ssl, subprocess, sys
from urllib.parse import parse_qs, urlparse
import websockets
from websockets.datastructures import Headers
from websockets.http11 import Response
from cryptography import x509
from androidtvremote2 import polo_pb2 as polo, remotemessage_pb2 as remote

LOG, DIR = open(sys.argv[1], "a", buffering=1), sys.argv[2]
def log(*a): print(*a, file=LOG)

cert, key = f"{DIR}/tv.crt", f"{DIR}/tv.key"
subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", key, "-out", cert, "-days", "30", "-subj", "/CN=SmartViewSDK"], check=True, capture_output=True)

# ---- Samsung ----
on = True
def info(connection, request):
    if request.path != "/api/v2/": return None
    body = json.dumps({"device": {"type": "Samsung SmartTV", "name": "[TV] Samsung Stube", "modelName": "QE55Q80", "id": "uuid:test", "TokenAuthSupport": "true",
                                  "FrameTVSupport": "false", "PowerState": "on" if on else "standby", "wifiMac": "aa:bb:cc:dd:ee:ff"}}).encode()
    return Response(200, "OK", Headers({"Content-Type": "application/json", "Content-Length": str(len(body))}), body)

async def samsung(ws):
    global on
    token = parse_qs(urlparse(ws.request.path).query).get("token", [None])[0]
    log("SAMSUNG verbunden", "mit Schlüssel" if token == "4711" else "fragt")
    if token != "4711": await asyncio.sleep(4)  # jemand wählt „Zulassen“
    await ws.send(json.dumps({"event": "ms.channel.connect", "data": {"id": "1", "token": "4711"}}))
    async for message in ws:
        code = json.loads(message)["params"]["DataOfCmd"]
        if code == "KEY_POWER": on = not on
        log("SAMSUNG", code)

# ---- Google TV ----
def trusting():
    c = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); c.load_cert_chain(cert, key)
    # Google TV will ein Zertifikat sehen, kennt den Aussteller aber nicht. Python kann das nur mit bekanntem Aussteller,
    # darum trägt der Test das Zertifikat der App vorher hier ein.
    c.verify_mode = ssl.CERT_REQUIRED; c.load_verify_locations(f"{DIR}/app.crt")
    return c

async def read(r, kind):
    size = shift = 0
    while True:
        b = (await r.readexactly(1))[0]; size |= (b & 127) << shift; shift += 7
        if b < 128: break
    m = kind(); m.ParseFromString(await r.readexactly(size)); return m

def write(w, m):
    data, size, head = m.SerializeToString(), m.ByteSize(), b""
    while size > 127: head += bytes([size & 127 | 128]); size >>= 7
    w.write(head + bytes([size]) + data)

def numbers(der):
    n = x509.load_der_x509_certificate(der).public_key().public_numbers()
    return b"".join(v.to_bytes((v.bit_length() + 7) // 8, "big") for v in (n.n, n.e))

async def pairing(r, w):
    def ok(): return polo.OuterMessage(protocol_version=2, status=200)
    try:
        m = await read(r, polo.OuterMessage); log("GOOGLE koppeln", m.pairing_request.client_name)
        a = ok(); a.pairing_request_ack.server_name = "tv"; write(w, a)
        m = await read(r, polo.OuterMessage); assert m.options.input_encodings[0].symbol_length == 6
        a = ok(); a.options.preferred_role = 2; write(w, a)
        m = await read(r, polo.OuterMessage); assert m.configuration.client_role == 1
        own = ssl.PEM_cert_to_DER_cert(open(cert).read())
        secret = hashlib.sha256(numbers(w.get_extra_info("ssl_object").getpeercert(True)) + numbers(own) + bytes.fromhex("4F21")).digest()
        log("GOOGLE Code", f"{secret[0]:02X}4F21")
        a = ok(); a.configuration_ack.SetInParent(); write(w, a)
        m = await read(r, polo.OuterMessage); assert m.secret.secret == secret
        a = ok(); a.secret_ack.secret = secret; write(w, a); log("GOOGLE gekoppelt")
        await w.drain()
    except asyncio.IncompleteReadError: log("GOOGLE Koppeln abgebrochen")

async def keys(r, w):
    m = remote.RemoteMessage(); m.remote_configure.code1 = 639; m.remote_configure.device_info.model = "Google TV Streamer"; write(w, m)
    try:
        while True:
            m = await read(r, remote.RemoteMessage)
            if m.HasField("remote_configure"):
                log("GOOGLE Funktionen", m.remote_configure.code1); a = remote.RemoteMessage(); a.remote_set_active.SetInParent(); write(w, a)
            elif m.HasField("remote_set_active"):
                a = remote.RemoteMessage(); a.remote_start.started = True; write(w, a)
                a = remote.RemoteMessage(); a.remote_ping_request.val1 = 5; write(w, a)
            elif m.HasField("remote_ping_response"): log("GOOGLE Pong", m.remote_ping_response.val1)
            elif m.HasField("remote_key_inject"): log("GOOGLE", remote.RemoteKeyCode.Name(m.remote_key_inject.key_code), m.remote_key_inject.direction)
    except asyncio.IncompleteReadError: pass

async def main():
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); tls.load_cert_chain(cert, key)
    await websockets.serve(samsung, "0.0.0.0", 8001, process_request=info)
    await websockets.serve(samsung, "0.0.0.0", 8002, process_request=info, ssl=tls)
    while not os.path.exists(f"{DIR}/app.crt"): await asyncio.sleep(0.3)
    await asyncio.start_server(pairing, "0.0.0.0", 6467, ssl=trusting())
    await asyncio.start_server(keys, "0.0.0.0", 6466, ssl=trusting())
    log("GOOGLE bereit"); await asyncio.Future()
asyncio.run(main())
