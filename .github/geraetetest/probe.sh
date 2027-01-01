#!/bin/bash
# Vorübergehend: lässt den Test laufen und sagt, ob der Emulator ihn überlebt hat.
here=$(dirname "$0"); adb shell setprop debug.mp.probe "$OHNE"; echo "OHNE: $(adb shell getprop debug.mp.probe)"
p=$(pgrep -f qemu-system | while read i; do [[ $(readlink /proc/$i/exe) == *qemu-system* ]] && echo $i; done | head -1); echo "EMULATOR $p $(readlink /proc/$p/exe)"; cp /proc/$p/maps maps.txt
if [ -n "$MIT_GDB" ]; then sudo gdb -batch -x "$here/probe.gdb.py" -p "$p" > gdb.txt 2>&1 & sleep 15; fi
bash "$here/start.sh" "$@"; rc=$?
kill -0 "$p" 2>/dev/null && [[ $(ps -o stat= -p $p) != Z* ]] && echo "ERGEBNIS ohne=$OHNE api=$(adb shell getprop ro.build.version.sdk) LEBT rc=$rc" || echo "ERGEBNIS ohne=$OHNE TOT rc=$rc"
sudo dmesg | grep -i segfault | tail -3
if [ -n "$MIT_GDB" ]; then echo ==GDB; grep -v '^\[New\|^\[Thread\|^SH ' gdb.txt | cut -c1-300 | tail -250; echo ==SHADER; sort -u shader.txt | gzip -9 | base64 -w 4000; echo ==ENDE; fi
sudo pkill gdb; exit 0
