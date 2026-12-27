#!/system/bin/sh
# Universal Root Boot Hook (/data/adb/service.d/edgenode_autostart.sh)
# Compatible with APatch, KernelSU, and Magisk
BASE=/data/adb/edgenode
[ -x "$BASE/bin/edgenode_ctl" ] || exit 0
until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 8
"$BASE/bin/edgenode_mon_ctl" start >/dev/null 2>&1 || true
"$BASE/bin/edgenode_guard" start >/dev/null 2>&1 || true
"$BASE/bin/edgenode_auto" start >/dev/null 2>&1 || true
[ -x "$BASE/bin/syncthing" ] && "$BASE/bin/edgenode_ctl" syncthing-start >/dev/null 2>&1 || true
[ -x "$BASE/debian/rootfs/usr/sbin/sshd" ] && "$BASE/bin/edgenode_ctl" sshd-start >/dev/null 2>&1 || true
