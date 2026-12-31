package com.op12.workstation.domain;

import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.data.RuntimeLocator;

/** One privileged invocation keeps stop, mount/ref verification, and removal fail-closed. */
public final class CleanupPlan {
    private CleanupPlan() {}

    public static String command(StackMode stack) {
        if (stack != StackMode.EDGENODE && stack != StackMode.SHIZUKU_SHELL) {
            throw new IllegalArgumentException("Only managed runtimes can be removed");
        }
        boolean root = stack == StackMode.EDGENODE;
        String base = root ? RuntimeLocator.EDGENODE_ROOT : RuntimeLocator.SHIZUKU_ROOT;
        String stop = root ? """
                rm -f /data/adb/service.d/edgenode_autostart.sh
                "$base/bin/edgenode_auto" stop
                "$base/bin/edgenode_guard" stop
                "$base/bin/edgenode_mon_ctl" stop
                "$base/bin/edgenode_ctl" fileshare-stop
                "$base/bin/edgenode_ctl" sshd-stop
                "$base/bin/edgenode_ctl" syncthing-stop
                """ : """
                for action in guard-stop fileshare-stop syncthing-stop mon-stop; do
                    "$base/bin/edgenode_shell_ctl" "$action"
                done
                """;
        return "set -e\nbase=" + base + "\nowner=" + (root ? "0" : "2000") + "\n" + """
                [ "$(id -u)" = "$owner" ] || exit 40
                [ "$(readlink -f "$base")" = "$base" ] || exit 40
                [ "$(stat -c %u "$base")" = "$owner" ] || exit 40
                ([ -f "$base/.installed" ] && [ ! -L "$base/.installed" ]) || ([ -f "$base/.managed" ] && [ ! -L "$base/.managed" ]) || exit 40
                [ ! -L "$base/bin" ] || exit 40
                [ ! -e /data/adb/ap/bin/op12_ws ] || exit 40
                no_mounts_or_refs() {
                    dir="$1"
                    awk -v dir="$dir" '$5 == dir || index($5,dir "/")==1 {busy=1} END {exit (busy || !NR)}' /proc/self/mountinfo || return 1
                    if [ "$owner" = 0 ]; then
                        awk -v dir="$dir" '$5 == dir || index($5,dir "/")==1 {busy=1} END {exit (busy || !NR)}' /proc/1/mountinfo || return 1
                        for mf in /proc/[0-9]*/mountinfo; do
                            [ -r "$mf" ] || continue
                            awk -v dir="$dir" '$5 == dir || index($5,dir "/")==1 {busy=1} END {exit busy}' "$mf" || return 1
                        done
                        for p in /proc/[0-9]*; do
                            [ -d "$p" ] || continue
                            [ "$p" = "/proc/$$" ] && continue
                            for lnk in "$p/root" "$p/cwd" "$p"/fd/*; do
                                [ -L "$lnk" ] || continue
                                t=$(readlink "$lnk" 2>/dev/null || echo "")
                                case "$t" in
                                    "$dir"|"$dir"/*) return 1 ;;
                                esac
                            done
                        done
                    else
                        for p in /proc/[0-9]*; do
                            [ -d "$p" ] && [ -r "$p/cwd" ] || continue
                            [ "$p" = "/proc/$$" ] && continue
                            for lnk in "$p/cwd" "$p"/fd/*; do
                                [ -L "$lnk" ] || continue
                                t=$(readlink "$lnk" 2>/dev/null || echo "")
                                case "$t" in
                                    "$dir"|"$dir"/*) return 1 ;;
                                esac
                            done
                        done
                    fi
                }
                """ + stop + """
                no_mounts_or_refs "$base" || { echo "Active mounts or process references remain. Cleanup aborted." >&2; exit 42; }
                old="$base.removing.$$"
                [ ! -e "$old" ] && [ ! -L "$old" ] || exit 43
                mv "$base" "$old"
                no_mounts_or_refs "$old" || { mv "$old" "$base"; exit 44; }
                rm -rf "$old"
                """;
    }
}
