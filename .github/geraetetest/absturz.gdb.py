import gdb, hashlib
for c in ("set pagination off", "set print thread-events off", "set breakpoint pending on", "handle all nostop noprint pass", "handle SIGSEGV stop print", "handle SIGBUS stop print", "handle SIGABRT stop print", "handle SIGILL stop print", "handle SIGFPE stop print", "handle SIGTRAP stop"): gdb.execute(c)
out = open("shader.txt", "a"); seen = set()
class Source(gdb.Breakpoint):
    def stop(self):
        try:
            n = int(gdb.parse_and_eval("(int)$rsi")); at = int(gdb.parse_and_eval("(unsigned long)$rdx")); lens = int(gdb.parse_and_eval("(unsigned long)$rcx")); m = gdb.selected_inferior(); text = ""
            for i in range(n):
                p = int.from_bytes(bytes(m.read_memory(at + 8 * i, 8)), "little"); k = int.from_bytes(bytes(m.read_memory(lens + 4 * i, 4)), "little", signed=True) if lens else -1
                text += gdb.Value(p).cast(gdb.lookup_type("char").pointer()).string(errors="replace", **({"length": k} if k >= 0 else {}))
            h = hashlib.sha1(text.encode()).hexdigest()[:10]
            if h not in seen: seen.add(h); out.write(f"{len(seen):04d} {text!r}\n"); out.flush()
        except Exception as e: print("Fehler", e)
        return False
libs = [o.filename for o in gdb.objfiles() if "GLES" in (o.filename or "") or "EGL" in (o.filename or "")]; print("LIBS", libs)
for s in ("glShaderSource",): print(gdb.execute(f"info functions ^{s}$", to_string=True)); Source(s)
gdb.execute("continue")
for c in ("p $_siginfo.si_signo", "p/x $_siginfo._sifields._sigfault.si_addr", "info threads", "bt 30", "x/60i $pc-180", "x/16i $pc", "info registers", "info all-registers xmm0 xmm1 xmm2 xmm3 xmm4 xmm5 xmm6 xmm7", "thread apply all bt 12"):
    print("##", c)
    try: gdb.execute(c)
    except Exception as e: print("Fehler", e)
gdb.execute("kill")
