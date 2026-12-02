#!/bin/bash
set -euo pipefail

ROOT=/tmp/uac-qemu
KVER=$(ls /usr/lib/modules | grep -v WSL | head -1)
KDIR=/usr/lib/modules/$KVER
KERNEL=/boot/vmlinuz-$KVER

echo "kernel=$KERNEL"
echo "kver=$KVER"
ls -la "$KERNEL"

rm -rf "$ROOT"
mkdir -p "$ROOT/initrd"/{bin,probe,lib/modules,proc,sys,dev,tmp}

cp /bin/busybox "$ROOT/initrd/bin/busybox"
chmod +x "$ROOT/initrd/bin/busybox"
for d in xhci-pci xhci-pci-renesas; do
  cp "$KDIR/kernel/drivers/usb/host/$d.ko" "$ROOT/initrd/lib/modules/"
done
cp /tmp/uac-probe "$ROOT/initrd/probe/uac-probe"
chmod +x "$ROOT/initrd/probe/uac-probe"

cat > "$ROOT/initrd/init" <<'INIT'
#!/bin/busybox sh
/bin/busybox --install -s
mount -t proc none /proc
mount -t sysfs none /sys
mount -t devtmpfs none /dev
mkdir -p /dev/pts
mount -t devpts none /dev/pts
echo "=== INIT ==="
insmod /lib/modules/xhci-pci-renesas.ko 2>&1 || true
insmod /lib/modules/xhci-pci.ko 2>&1 || true
sleep 2
echo "=== USB DEVICES ==="
ls -l /dev/bus/usb/*/ 2>&1 || echo "none"
echo "=== DMESG USB ==="
dmesg | grep -iE 'usb|xhci|audio' | tail -30
echo "=== PROBE ==="
/probe/uac-probe
echo "=== END ==="
sync
poweroff -f
INIT
chmod +x "$ROOT/initrd/init"

cd "$ROOT/initrd"
find . -print0 | cpio --null -o -H newc --quiet | gzip -9 > "$ROOT/initrd.cpio.gz"
ls -la "$ROOT/initrd.cpio.gz"
echo "OK"
