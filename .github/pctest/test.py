"""Bedient das installierte MeinPlayer-PC mit Maus und Tastatur, gegen den simulierten Anbieter. Läuft unter Windows und zum Ausprobieren unter Linux (xdotool).
Aufruf: test.py <Programm> <Ordner mit live.ts und movie.mkv> [Sekunden Belastung] [Zufallsfolge]"""
import base64,glob,io,os,random,subprocess,sys,threading,time
APP,MEDIA=sys.argv[1:3]; STRESS=int(sys.argv[3]) if len(sys.argv)>3 else 60; SEED=int(sys.argv[4]) if len(sys.argv)>4 else 3
HERE=os.path.dirname(os.path.abspath(__file__)); WIN=os.name=='nt'
DATA=os.path.join(os.environ['LOCALAPPDATA'],'MeinPlayer') if WIN else os.environ['MEINPLAYER_DATEN']; LOG=os.path.join(DATA,'protokoll.txt')
from PIL import Image

if WIN:
    import ctypes; from ctypes import wintypes; from PIL import ImageGrab
    u=ctypes.windll.user32; u.SetProcessDPIAware()
    VK={'Tab':9,'Return':13,'Escape':27,'space':32,'Left':37,'Up':38,'Right':39,'Down':40,'Prior':33,'Next':34,'ctrl':17,'alt':18,'F11':122}
    def key(k):
        ks=[VK.get(p) or ord(p.upper()) for p in k.split('+')]
        for c in ks: u.keybd_event(c,0,1 if 33<=c<=40 else 0,0)
        for c in reversed(ks): u.keybd_event(c,0,2|(1 if 33<=c<=40 else 0),0)
    def move(x,y): u.SetCursorPos(int(x),int(y))
    def click(): u.mouse_event(2,0,0,0,0); u.mouse_event(4,0,0,0,0)
    def wheel(n): u.mouse_event(0x800,0,0,ctypes.c_uint(120*n),0)
    def window():
        # Fällt die Grafikkarte aus, öffnet die App ihr Fenster neu.
        for _ in range(15):
            h=u.FindWindowW(None,'MeinPlayer-PC')
            if h or app.poll() is not None: break
            time.sleep(.1)
        if not h: return None
        r=wintypes.RECT(); u.GetWindowRect(h,ctypes.byref(r)); return h,r.left,r.top,r.right-r.left,r.bottom-r.top
    def front():
        # Ein Klick auf die Titelleiste holt jedes Fenster nach vorn; die Taste Alt würde dort das Fenstermenü öffnen.
        w=window()
        if w: u.SetForegroundWindow(w[0]); move(w[1]+w[3]/2,w[2]+14); click()
    def close(): u.PostMessageW(window()[0],0x10,0,0)
    u.WindowFromPoint.argtypes=[wintypes.POINT]
    for f in (u.WindowFromPoint,u.GetForegroundWindow,u.FindWindowW): f.restype=wintypes.HWND
    for f in (u.IsIconic,u.SetForegroundWindow): f.argtypes=[wintypes.HWND]
    u.GetWindowThreadProcessId.argtypes=[wintypes.HWND,ctypes.POINTER(wintypes.DWORD)]
    u.ShowWindow.argtypes=[wintypes.HWND,ctypes.c_int]
    def owner(h): p=wintypes.DWORD(); u.GetWindowThreadProcessId(h,ctypes.byref(p)); return p.value
    def mine():
        """Gehen Tasten an die App?"""
        h=u.FindWindowW(None,'MeinPlayer-PC'); return bool(h) and owner(u.GetForegroundWindow())==owner(h)
    def under():
        """Träfe ein Klick jetzt die App? Dahinter liegt das Fenster, das diesen Rechner steuert."""
        h=u.FindWindowW(None,'MeinPlayer-PC'); p=wintypes.POINT(); u.GetCursorPos(ctypes.byref(p)); return bool(h) and owner(u.WindowFromPoint(p))==owner(h)
    def recover():
        """Holt die App zurück und räumt weg, was davor liegt."""
        for _ in range(12):
            w=window()
            if not w or mine(): return
            f=u.GetForegroundWindow(); c=ctypes.create_unicode_buffer(200); u.GetClassNameW(f,c,200)
            if f and owner(f)!=owner(w[0]) and c.value not in ('Progman','WorkerW','Shell_TrayWnd'): u.ShowWindow(f,6); time.sleep(.3)
            if u.IsIconic(w[0]): u.ShowWindow(w[0],9); time.sleep(.3)
            u.SetForegroundWindow(w[0]); time.sleep(.2)
            if not mine():
                w=window()
                if w: move(w[1]+w[3]/2,w[2]+14); under() and click()
            time.sleep(.3)
    def ahead():
        h=u.GetForegroundWindow(); t=ctypes.create_unicode_buffer(200); c=ctypes.create_unicode_buffer(200); u.GetWindowTextW(h,t,200); u.GetClassNameW(h,c,200); return f'{t.value} [{c.value}]'
    def clip(t): subprocess.run('clip',input=t.encode(),check=True)
    grab=ImageGrab.grab
else:
    x=lambda *a: subprocess.run(['xdotool',*map(str,a)],capture_output=True,text=True).stdout
    key=lambda k:x('key',k); move=lambda a,b:x('mousemove',int(a),int(b)); click=lambda:x('click',1); wheel=lambda n:x('click',4 if n>0 else 5)
    def window():
        i=x('search','--onlyvisible','--name','^MeinPlayer-PC$').split()
        if not i: return None
        g=dict(l.split('=') for l in x('getwindowgeometry','--shell',i[-1]).split()); return i[-1],int(g['X']),int(g['Y']),int(g['WIDTH']),int(g['HEIGHT'])
    mine=under=lambda:True
    recover=lambda:None
    ahead=lambda:x('getactivewindow','getwindowname').strip()
    front=lambda:x('windowactivate','--sync',window()[0])
    def close(): subprocess.run(['xdotool','key','alt+F4'])
    def clip(t): subprocess.Popen(['xclip','-selection','clipboard'],stdin=subprocess.PIPE).communicate(t.encode())
    grab=lambda:Image.open(io.BytesIO(subprocess.run(['import','-window','root','png:-'],capture_output=True).stdout)).convert('RGB')

def log(): return open(LOG,encoding='utf-8',errors='replace').read() if os.path.exists(LOG) else ''
def shot(name):
    i=grab().convert('RGB'); i.thumbnail((1100,800)); b=io.BytesIO(); i.save(b,'JPEG',quality=60); print('BILD',name,base64.b64encode(b.getvalue()).decode(),flush=True)
def until(what,ok,seconds=30):
    end=time.time()+seconds
    while time.time()<end:
        if ok(): print('ok:',what,flush=True); return
        if app.poll() is not None: break
        time.sleep(.3)
    shot('fehler'); print(log()[-3000:])
    if app.poll() is not None: crash()
    sys.exit(f'FEHLER: {what}'+(f' (beendet mit {app.poll()})' if app.poll() is not None else ''))
def at(fx,fy): _,a,b,w,h=window(); move(a+w*fx,b+h*fy); time.sleep(.15)
def hit(fx,fy): at(fx,fy); click(); time.sleep(.6)
def runs(): return log().count(' Läuft (')
def moving():
    """Bewegt sich das Bild? Verglichen wird die Mitte des Fensters."""
    _,a,b,w,h=window(); box=(int(a+w*.2),int(b+h*.25),int(a+w*.8),int(b+h*.7))
    one=grab().crop(box).convert('L').tobytes(); time.sleep(.5); two=grab().crop(box).convert('L').tobytes()
    return one!=two and len(set(one))>8
def intro_off():
    """Haben die Zufallsklicks den Vorspann in den Einstellungen abgeschaltet? Dann fehlt er zu Recht."""
    f=os.path.join(DATA,'family.json'); off=os.path.exists(f) and '"intro":false' in open(f,encoding='utf-8').read()
    if off: print('ok: Vorspann ist in den Einstellungen aus')
    return off
def start():
    global app
    app=subprocess.Popen([APP]); until('Fenster da',lambda:window() is not None,60); time.sleep(2); shot('0_vorspann'); mine=lambda:log().split('MeinPlayer-PC 3')[-1]
    until('Vorspann vorbei',lambda:'Vorspann zu Ende' in mine(),15); assert 'Bilder' in mine() or intro_off(),'Vorspann ohne Bild'; time.sleep(1); front(); time.sleep(.5)
def crash():
    """Stürzt Java selbst ab, schreibt es auf, wo. Sonst weiß höchstens Windows etwas."""
    for f in glob.glob(os.path.join(os.path.dirname(APP),'**','absturz.log'),recursive=True)+glob.glob(os.path.join(os.path.dirname(os.path.dirname(APP)),'lib','app','absturz.log')):
        t=open(f,encoding='utf-8',errors='replace').read(); print('----',f,len(t)); print(t[:14000])
    if WIN: print(subprocess.run(['powershell','-NoProfile','-c',"Get-WinEvent -FilterHashtable @{LogName='Application';Level=1,2} -MaxEvents 4 -ErrorAction SilentlyContinue | Format-List TimeCreated,ProviderName,Message"],capture_output=True,text=True,errors='replace').stdout[:5000])
def memory():
    if WIN:
        o=subprocess.run(['powershell','-NoProfile','-c',"(Get-Process MeinPlayer-PC | Measure-Object WorkingSet64 -Sum).Sum/1MB"],capture_output=True,text=True).stdout.strip().replace(',','.')
        return int(float(o or 0))
    return int(subprocess.run(['ps','-o','rss=','-p',str(app.pid)],capture_output=True,text=True).stdout or 0)//1024

web=subprocess.Popen([sys.executable,'-u',os.path.join(HERE,'..','geraetetest','server.py'),MEDIA],stdout=open(os.path.join(MEDIA,'server.log'),'w'),stderr=subprocess.STDOUT,env={**os.environ,'PYTHONIOENCODING':'utf-8'})
def requests(): return open(os.path.join(MEDIA,'server.log'),encoding='utf-8',errors='replace').read()
try:
    clip('http://localhost:18080/get.php?username=test&password=geheim&type=m3u_plus')
    start(); shot('1_anmelden')
    until('VLC bereit',lambda:'bereit' in log())
    assert log().splitlines()[0].endswith('tag') or 'Mittwoch' in log(),'Datum ist nicht deutsch: '+log().splitlines()[0]
    key('Tab'); time.sleep(.3); key('Return')
    until('angemeldet',lambda:'get_series ' in requests()); time.sleep(4); shot('2_start')
    key('ctrl+2'); time.sleep(4); shot('3_live')
    # Der Startknopf der ersten Karte steht je nach Fensterbreite woanders; ein Klick auf die Karte selbst geht immer.
    hit(.4,.3)
    until('Sender läuft',lambda:runs()==1); time.sleep(2); until('Bild bewegt sich',moving); shot('4_sender')
    key('l'); time.sleep(1.5); shot('5_senderliste'); key('l'); time.sleep(.5)
    key('Right'); until('nächster Sender läuft',lambda:runs()==2)
    key('Right'); until('RTL ist tot, andere Qualität läuft',lambda:runs()==3,40)
    key('m'); time.sleep(.5); key('m')
    before=window()[1:]; key('f'); time.sleep(2.5); until('Vollbild bewegt sich',moving); shot('6_vollbild')
    assert window()[1:]==(0,0,*grab().size),f'Vollbild ist {window()}, Bildschirm {grab().size}'
    key('f'); time.sleep(2); assert window()[1:]==before,f'nach dem Vollbild {window()[1:]} statt {before}'
    if WIN:
        u.ShowWindow(window()[0],3); time.sleep(1.5); big=window()[1:]; key('f'); time.sleep(2); assert window()[1:]==(0,0,*grab().size); key('f'); time.sleep(2.5)
        assert window()[1:]==big,f'nicht mehr maximiert: {window()[1:]} statt {big}'; u.ShowWindow(window()[0],9); time.sleep(1); print('ok: maximiert, Vollbild und zurück')
    key('f'); time.sleep(2)
    key('p'); time.sleep(2.5); shot('7_klein')
    w=window(); assert w[3]<900,f'kleines Fenster ist {w}'
    key('p'); time.sleep(2.5); print('Fenster',window()[1:]); assert window()[3]>700
    key('Escape'); time.sleep(1.5); shot('8_miniatur')
    key('ctrl+3'); time.sleep(3); hit(.35,.35); time.sleep(3); shot('9_film')
    n=runs(); key('Tab'); at(.4,.45)
    for fy in (.40,.44,.48,.52,.56):
        if runs()>n or ' Öffne Film' in log(): break
        hit(.35,fy); time.sleep(1.5)
    until('Film läuft',lambda:runs()>n); time.sleep(1); until('Film bewegt sich',moving)
    key('Right'); key('Right'); time.sleep(3); shot('10_film'); key('space'); time.sleep(1.5); assert not moving(),'Pause hält das Bild nicht an'
    key('space'); time.sleep(1.5); until('geht weiter',moving)
    # Ein zweiter Start holt nur das erste Fenster nach vorn.
    second=subprocess.Popen([APP]); assert second.wait(40)==0; print('ok: zweiter Start beendet sich'); time.sleep(1.5)
    # Fenster umbauen, während das Bild läuft: Daran scheitern Grafiktreiber am ehesten.
    random.seed(SEED); end=time.time()+min(60,STRESS); n=0
    while time.time()<end:
        key(random.choice(('f','f','p','F11')))
        if WIN and random.random()<.5:
            h=window()
            if h: u.ShowWindow(h[0],random.choice((3,9))) if random.random()<.4 else u.MoveWindow(h[0],random.randint(0,200),random.randint(0,100),random.randint(400,1000),random.randint(300,700),True)
        time.sleep(random.uniform(.05,.9)); n+=1
        if app.poll() is not None: shot('absturz'); crash(); sys.exit(f'FEHLER: abgestürzt beim {n}. Umbau, Code {app.poll()}')
    time.sleep(2); w=window()
    if w[1:]==(0,0,*grab().size): key('f'); time.sleep(1.5)
    elif w[3]<700: key('p'); time.sleep(1.5)
    front(); time.sleep(.5); until(f'{n} Umbauten des Fensters',moving); shot('10_umbauten')
    print('Speicher vorher',memory(),'MB'); end=time.time()+STRESS; n=0; high=[]; random.seed(SEED); did=[]; last=time.time(); lost=there=0
    keys=['Left','Right','Up','Down','space','m','l','p','f','Escape','Escape','Tab','Return','ctrl+1','ctrl+2','ctrl+3','ctrl+4','ctrl+5','Prior','Next','alt+Left','a']
    while time.time()<end:
        if app.poll() is not None: shot('absturz'); print('Zuletzt:',' '.join(did[-25:])); print(log()[-6000:]); crash(); sys.exit(f'FEHLER: abgestürzt nach {n} Eingaben, Code {app.poll()}')
        if not mine(): lost+=1; recover()
        w=window()
        r=random.random()
        if r<.5: k=random.choice(keys); did.append(k); mine() and key(k)
        elif w and r<.9:
            fx,fy=random.uniform(.02,.98),random.uniform(.1,.97); did.append(f'({fx:.2f},{fy:.2f})')
            # Im kleinen Fenster liegt das X in Reichweite; ein Treffer schliesst die App zu Recht.
            if w[3]*(1-fx)>80 or w[4]*fy>50: move(w[1]+w[3]*fx,w[2]+w[4]*fy); under() and click()
        else: did.append('Rad'); z=random.choice((3,-3,-6)); under() and wheel(z)
        n+=1; there+=mine(); time.sleep(random.uniform(0,.12))
        if time.time()-last>10:
            last=time.time(); high.append(memory()); print(f'   {n} Eingaben, {high[-1]} MB, {w and w[1:]}, vorn: {ahead()}, zuletzt',*did[-60:],flush=True)
            if len(high)%2: shot(f'belastung_{len(high)}')
    print('ok:',n,'zufällige Eingaben,',there,'davon in der App,',lost,'mal zurückgeholt. Speicher',high,'MB'); assert there>n*.9,'Die Eingaben gingen an ein anderes Fenster'; time.sleep(2.5); shot('11_danach')
    for _ in range(4): key('Escape'); time.sleep(.4)
    if app.poll() is None: front(); time.sleep(.5); close()
    t=time.time()
    try: app.wait(20)
    except subprocess.TimeoutExpired: shot('haengt'); print(log()[-3000:]); sys.exit('FEHLER: schliesst nicht')
    print(f'ok: geschlossen nach {time.time()-t:.1f} s'); assert ' Geschlossen' in log()
    new,old=os.path.join(DATA,'zugaenge.bin'),os.path.join(DATA,'zugang.bin')
    if WIN:
        assert b'geheim' not in open(new,'rb').read(),'Zugangsdaten unverschlüsselt'
        # So lag der Zugang bis Version 3.1 da. Nach dem Update muss man angemeldet bleiben.
        os.remove(new); subprocess.run(['powershell','-NoProfile','-c',"Add-Type -AssemblyName System.Security; $b=[Text.Encoding]::UTF8.GetBytes('{\"server\":\"http://localhost:18080\",\"username\":\"test\",\"password\":\"geheim\"}'); [IO.File]::WriteAllBytes($env:ALT,[Security.Cryptography.ProtectedData]::Protect($b,$null,'CurrentUser'))"],check=True,env={**os.environ,'ALT':old})
    before=requests().count('player_api.php?username=test&password=geheim HTTP'); start()
    until('nach Neustart noch angemeldet',lambda:requests().count('player_api.php?username=test&password=geheim HTTP')>before); time.sleep(4); shot('12_neustart'); assert os.path.exists(new) and not os.path.exists(old),'Zugang aus 3.1 nicht umgezogen'
    drawing=[l for l in log().splitlines() if 'Bildpuffer' in l]; print('Zeichnen:',drawing)
    if 'grafikfehler=3' in os.environ.get('JAVA_TOOL_OPTIONS',''): assert len(drawing)==2,'vorgetäuschter Ausfall blieb aus'
    bad=[l for l in log().splitlines() if 'Fehler in' in l or 'Befehl an VLC' in l or 'nicht lesbar' in l]
    if bad: print(log()[-6000:]); sys.exit(f'FEHLER im Protokoll: {bad[:3]}')
    assert 'geheim' not in log(),'Zugangsdaten im Protokoll'
    print('ALLES GUT')
finally:
    print('---- Protokoll'); print(log()[-2500:]); web.kill()
    try: app.kill()
    except Exception: pass
