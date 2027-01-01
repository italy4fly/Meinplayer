"""Simulierter Xtream-Anbieter mit erfundenen Daten für den Gerätetest. Aufruf: server.py <Ordner mit live.ts und movie.mkv>"""
import sys,http.server,json,time,base64,os,re,select,socket,struct,threading,zlib
from urllib.parse import urlparse,parse_qs
D=sys.argv[1]; now=int(time.time()); b=lambda s:base64.b64encode(s.encode()).decode()
CH="Das Erste,ZDF,RTL,SAT.1,ProSieben,VOX,kabel eins,RTLZWEI,3sat,ARTE,Tele 5,DMAX,ServusTV,ORF 1,SRF 1,KiKA".split(',')
EP=[(701,1,1,"Der Anfang"),(702,1,2,"Am See"),(703,1,3,"Heimweg"),(704,2,1,"Ein neues Jahr")]
MV="Der Schuh des Manitu (2001),Das Boot (1981),Good Bye Lenin (2003),Lola rennt (1998),Das Leben der Anderen (2006),Metropolis (1927),Nosferatu (1922),Victoria (2015),Systemsprenger (2019)".split(',')
def logo(w=176,h=112):
    """Scharfkantiges Karomuster: Wird es zu klein geladen und vergrößert, fällt das im Bild sofort auf."""
    rows=b''.join(b'\0'+b''.join(b'\xff\xff\xff' if (x//16+y//16)%2 else b'\xff\x7a\x00' for x in range(w)) for y in range(h))
    part=lambda t,d: struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d))
    return b'\x89PNG\r\n\x1a\n'+part(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+part(b'IDAT',zlib.compress(rows))+part(b'IEND',b'')
LOGO=logo()
SLOW={"rate":0,"cut":0}  # /bremse?rate=2000000&cut=6000000: Filme kommen so langsam wie zu Hause, und einmal reisst die Leitung mittendrin
BUSY=set()  # Über diese Zugänge schaut gerade jemand anderes: /belegt?anna,bert
SHOWS=set()  # /serien?an: Der Anbieter hat auch eine Serie. Sonst nicht, die anderen Tests rechnen mit ihren Startseiten
OFF=[0]  # /aus?90: So viele Sekunden lang ist der Anbieter weg. Was offen ist, reisst ab, und niemand bekommt eine Antwort
def say(*a): sys.stdout.write(' '.join(map(str,a))+'\n'); sys.stdout.flush()  # in einem Stück, sonst geraten die Zeilen zweier Verbindungen ineinander
class Line:
    """Eine Verbindung, die ein Anbieter zählen würde. Steht über einen Zugang nach einer Sekunde noch eine ältere offen, gibt es davon zwei. Das steht dann im Protokoll."""
    lock=threading.Lock(); open=[]; count=0
    def __init__(s,sock,user,kind,file): s.sock,s.user,s.name,s.over=sock,user,f'{kind} {file}',False
    def gone(s):
        """Hat das Gerät aufgelegt? Das ist am Anschluss zu sehen, lange bevor das Schreiben scheitert."""
        if s.over: return True
        try: return bool(select.select([s.sock],[],[],0)[0]) and s.sock.recv(1,socket.MSG_PEEK)==b''
        except (OSError,ValueError): return True
    def __enter__(s):
        with Line.lock:
            Line.count+=1; s.number=Line.count; old=[l for l in Line.open if l.user==s.user and not l.gone()]; Line.open.append(s)
            say('STREAM AUF',s.number,s.name)
        if old: threading.Thread(target=s.watch,args=(old,),daemon=True).start()
    def watch(s,old):
        t=time.time()
        while time.time()-t<1:
            old=[l for l in old if not l.gone()]
            if not old: say(f'STREAM {s.number} kam {time.time()-t:.2f} s vor dem Auflegen des vorigen'); return
            time.sleep(0.02)
        say('ZWEI VERBINDUNGEN',s.number,s.name,'neben',*[f'{l.number} {l.name}' for l in old])
    def __exit__(s,*a):
        with Line.lock: s.over=True; Line.open.remove(s); say('STREAM ZU',s.number,s.name)
def genre(i):
    """Was auf der Seite eines Films steht. Die App holt diese Seiten nach und nach von selbst und glaubt ihnen mehr als ihrem Verzeichnis: Hiesse alles Komödie, gehörte nach zehn Minuten auch „Das Boot“ zum Lachen."""
    return ("Komödie","Krieg, Drama","Komödie, Drama","Thriller","Drama","Science-Fiction","Horror","Thriller","Drama")[i] if i<len(MV) else "Familie, Komödie" if i==50 else "Heimat"
def api(q,host):
    a=q.get('action',[None])[0]
    if a is None: return {"user_info":{"auth":1,"status":"Active","exp_date":str(now+9000000),"max_connections":"1","active_cons":"1" if q.get("username",[""])[0] in BUSY else "0","allowed_output_formats":["m3u8","ts"]},"server_info":{}}
    if a=='get_live_categories': return [{"category_id":"1","category_name":"|DE| VOLLPROGRAMM ★"},{"category_id":"2","category_name":"🇩🇪 DOKU"},{"category_id":"3","category_name":"UK | SPORTS"},{"category_id":"4","category_name":"ÖSTERREICH"}]
    if a=='get_live_streams': return [{"num":i+1,"name":f"DE ★ {n} {t}","stream_id":i*10+k,"stream_icon":f"http://{host}/logo.png" if n in ("Das Erste","KiKA") else "","category_id":"4" if 'ORF' in n else "1" if i<8 else "2","tv_archive":0} for i,n in enumerate(CH) for k,t in enumerate(["ᴴᴰ","ᶠᴴᴰ"])]+[{"num":99,"name":"UK: BBC","stream_id":999,"category_id":"3"}]
    if a=='get_vod_categories': return [{"category_id":"20","category_name":"DE - KLASSIKER"},{"category_id":"23","category_name":"DE - KINDERFILME"},{"category_id":"24","category_name":"DE - HEIMATFILME"}]
    if a=='get_vod_streams': return [{"name":"DE - "+n,"stream_id":i,"stream_icon":"","rating":"7.5","added":str(now-i),"category_id":"20","container_extension":"mkv"} for i,n in enumerate(MV)]+[{"name":"DE - Das Sams (2001)","stream_id":50,"stream_icon":"","rating":"7.0","added":str(now-999),"category_id":"23","container_extension":"mkv"}]+[{"name":f"DE - Heimatfilm {i}","stream_id":1000+i,"stream_icon":f"http://{host}/logo.png","rating":"5.0","added":str(now-5000-i),"category_id":"24","container_extension":"mkv"} for i in range(600)]
    if a=='get_vod_info': return {"info":{"plot":"Ein Testfilm.","genre":genre(int(q.get("vod_id",["0"])[0])),"duration_secs":300},"movie_data":{"container_extension":"mkv"}}
    if SHOWS and a=='get_series_categories': return [{"category_id":"30","category_name":"DE - KINDERSERIEN"}]
    if SHOWS and a=='get_series': return [{"series_id":7,"name":"DE - Bergdorf (2020)","cover":f"http://{host}/logo.png","rating":"7.5","last_modified":str(now),"category_id":"30"}]
    if SHOWS and a=='get_series_info': return {"info":{"plot":"Eine Testserie.","genre":"Familie"},"episodes":{str(n):[{"id":str(i),"season":t,"episode_num":e,"title":f"Bergdorf - S{t:02}E{e:02} - {name}","container_extension":"mkv","info":{"duration_secs":300}} for i,t,e,name in EP if t==n] for n in (1,2)}}
    # Ein Anbieter ohne Programmdaten: Das Programm muss aus der eigenen Quelle der App kommen, und zwar aus dem echten Netz.
    if a in ('get_short_epg','get_simple_data_table'): return {"epg_listings":[]}
    return []
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,f,*a): say(time.strftime('%H:%M:%S'),a[0],a[1],s.headers.get('Range',''))
    def do_GET(s):
        u=urlparse(s.path)
        if u.path=='/aus':
            OFF[0]=time.time()+int(u.query or 0); say('ANBIETER AUS',u.query,'s')
            with Line.lock:
                for l in Line.open:
                    try: l.sock.shutdown(socket.SHUT_RDWR)
                    except OSError: pass
            s.send_response(200); s.send_header('Content-Length',0); s.end_headers(); return
        if time.time()<OFF[0]: say('OHNE ANTWORT',time.strftime('%H:%M:%S'),u.path.split('/')[1]); s.close_connection=True; return
        if u.path.endswith('player_api.php'):
            d=json.dumps(api(parse_qs(u.query),s.headers['Host'])).encode(); s.send_response(200); s.send_header('Content-Length',len(d)); s.end_headers(); s.wfile.write(d); return
        if u.path=='/belegt': BUSY.clear(); BUSY.update(filter(None,u.query.split(','))); s.send_response(200); s.send_header('Content-Length',0); s.end_headers(); return
        if u.path=='/serien': SHOWS.clear(); SHOWS.update(filter(None,[u.query])); s.send_response(200); s.send_header('Content-Length',0); s.end_headers(); return
        if u.path=='/bremse': SLOW.update({k:int(v[0]) for k,v in parse_qs(u.query).items()}); s.send_response(200); s.send_header('Content-Length',0); s.end_headers(); return
        part=u.path.split('/'); paid=len(part)==5 and part[1] in ('live','movie','series')
        if paid and part[2] in BUSY: s.send_response(403); s.send_header('Content-Length',0); s.end_headers(); return
        if u.path=='/logo.png': s.send_response(200); s.send_header('Content-Type','image/png'); s.send_header('Content-Length',len(LOGO)); s.end_headers(); s.wfile.write(LOGO); return
        if u.path=='/stream128':
            # Das Kinderradio: ein mp3 ohne Ende, im Takt gesendet. Hierher kommt es, weil der Emulator diesen Rechner als Proxy nimmt.
            s.send_response(200); s.send_header('Content-Type','audio/mpeg'); s.send_header('icy-name','Probe'); s.send_header('icy-br','128'); s.send_header('Connection','close'); s.end_headers(); s.close_connection=True
            d=open(D+'/radio.mp3','rb').read(); t=time.time(); n=0
            try:
                while True:
                    k=n%len(d); part=d[k:k+4000]; s.wfile.write(part); n+=len(part); time.sleep(max(0,n/16000-5-(time.time()-t)))
            except Exception: print('Radio beendet nach',round(time.time()-t),'s',flush=True)
            return
        if not paid: return s.send(u)
        with Line(s.connection,part[2],part[1],part[4]): s.send(u)
    def send(s,u):
        if '/live/' in u.path:
            # 21 = beste Qualität von RTL ist "offline": Die App muss auf die andere ausweichen.
            if not u.path.endswith('.ts') or u.path.endswith('/21.ts'): s.send_response(404); s.send_header('Content-Length',0); s.end_headers(); return
            s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.send_header('Connection','close'); s.end_headers(); s.close_connection=True
            d=open(D+'/live.ts','rb').read(); rate=len(d)/120; t=time.time(); n=0
            try:
                while n<len(d):
                    s.wfile.write(d[n:n+18800]); n+=18800
                    w=n/rate-5-(time.time()-t)
                    if w>0: time.sleep(w)
            except Exception as e: print('client closed',time.strftime('%H:%M:%S'),type(e).__name__,f'nach {time.time()-t:.0f} s, {n*120//len(d)} s gesendet',flush=True)
            return
        p=D+'/movie.mkv' if '/movie/' in u.path or '/series/' in u.path else D+'/'+os.path.basename(u.path)
        if not os.path.isfile(p): s.send_response(404); s.send_header('Content-Length',0); s.end_headers(); return
        d=open(p,'rb').read(); m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range',''))
        a=int(m[1]) if m else 0; e=int(m[2]) if m and m[2] else len(d)-1
        s.send_response(206 if m else 200); s.send_header('Content-Length',e-a+1); s.send_header('Accept-Ranges','bytes')
        if m: s.send_header('Content-Range',f'bytes {a}-{e}/{len(d)}')
        s.end_headers()
        if SLOW['rate']:
            n=a
            try:
                while n<=e:
                    if SLOW['cut'] and n>=SLOW['cut']: SLOW['cut']=0; print('Leitung gekappt bei',n,flush=True); s.close_connection=True; return
                    k=min(65536,e+1-n); s.wfile.write(d[n:n+k]); n+=k; time.sleep(k/SLOW['rate'])
                print('Film ganz gesendet ab',a,flush=True)
            except Exception: print('Film abgebrochen bei',n,flush=True)
            return
        try: s.wfile.write(d[a:e+1])
        except Exception: pass
http.server.ThreadingHTTPServer(('0.0.0.0',18080),H).serve_forever()
