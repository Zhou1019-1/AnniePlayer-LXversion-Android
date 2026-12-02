#!/bin/bash
set -uo pipefail

ROOT=/tmp/uac-qemu
KVER=$(ls /usr/lib/modules | grep -v WSL | head -1)
MULTI="${1:-off}"
TAG="uac-$MULTI"

timeout 180 qemu-system-x86_64 \
  -machine q35 -m 512 -smp 2 \
  -kernel "/boot/vmlinuz-$KVER" \
  -initrd "$ROOT/initrd.cpio.gz" \
  -append "console=ttyS0 rdinit=/init panic=-1 loglevel=7 ignore_loglevel" \
  -nographic -no-reboot \
  -audiodev driver=none,id=aud0 \
  -device qemu-xhci,id=xhci \
  -device usb-audio,bus=xhci.0,audiodev=aud0,multi="$MULTI",pcap="$ROOT/$TAG.pcap" \
  2>&1 | tee "$ROOT/$TAG.log"

echo "=== pcap ==="
ls -la "$ROOT/$TAG.pcap" 2>&1
