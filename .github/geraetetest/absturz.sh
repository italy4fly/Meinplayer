#!/bin/bash
# Vorübergehend: lässt die Probe laufen und sagt, ob der Emulator sie überlebt hat.
here=$(dirname "$0")
p=$(pgrep -f qemu-system | while read i; do [[ $(readlink /proc/$i/exe) == *qemu-system* ]] && echo $i; done | head -1); echo "EMULATOR $p $(readlink /proc/$p/exe)"; export EMULATOR=$p
if [ -n "$MIT_GDB" ]; then sudo gdb -batch -x "$here/absturz.gdb.py" -p "$p" > gdb.txt 2>&1 & sleep 15; fi
bash "$here/start.sh" "$1" bilder absturz.py; rc=$?
kill -0 "$p" 2>/dev/null && [[ $(ps -o stat= -p $p) != Z* ]] && echo "ERGEBNIS stand=$STAND LEBT rc=$rc" || echo "ERGEBNIS stand=$STAND TOT rc=$rc"
sudo dmesg | grep -i segfault | tail -3
if [ -n "$MIT_GDB" ]; then echo ==GDB; grep -v '^\[New\|^\[Thread\|^SH ' gdb.txt | cut -c1-300 | tail -250; echo "==SHADER $(wc -l < shader.txt), mit Index $(grep -c uthresholds shader.txt)"; sort -u shader.txt | gzip -9 | base64 -w 4000; echo ==ENDE; fi
sudo pkill gdb; exit 0
