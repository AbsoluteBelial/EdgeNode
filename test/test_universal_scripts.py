#!/usr/bin/env python3
"""Local synthetic verification for universal EdgeNode bootstrap scripts (strictly read-only hygiene, zero real device touch, zero host signals)."""
import os
import shlex
import shutil
import subprocess
import tempfile

PROJECT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCRIPTS_DIR = os.path.join(PROJECT, "assets", "bootstrap", "scripts")
OP12_DIR = os.path.join(PROJECT, "op12")

UNIVERSAL_SCRIPTS = [
    "edgenode_lib.sh",
    "edgenode_hwprobe", "edgenode_perf", "edgenode_guard", "edgenode_auto",
    "edgenode_debian", "edgenode_ctl", "edgenode_mon_probe", "edgenode_mon_cgi",
    "edgenode_mon_ctl", "edgenode_autostart.sh", "edgenode_transcode.sh",
    "edgenode_shell_ctl", "edgenode_shell_probe", "edgenode_soft_guard",
]


def find_bash() -> str:
    env_bash = os.environ.get("EDGENODE_TEST_BASH")
    if env_bash and os.path.exists(env_bash):
        return env_bash
    git_exe = shutil.which("git")
    if git_exe:
        git_root = os.path.dirname(os.path.dirname(os.path.realpath(git_exe)))
        for rel in (("bin", "bash.exe"), ("usr", "bin", "bash.exe")):
            cand = os.path.join(git_root, *rel)
            if os.path.exists(cand):
                return cand
    for cand in (shutil.which("bash"), r"C:\Program Files\Git\bin\bash.exe"):
        if cand and os.path.exists(cand):
            if os.name == "nt" and cand.lower().endswith(r"\system32\bash.exe"):
                continue
            return cand
    return "bash"


BASH = find_bash()


def to_posix(path: str) -> str:
    p = path.replace("\\", "/")
    if len(p) >= 2 and p[1] == ":":
        return "/" + p[0].lower() + p[2:]
    return p


def check_hygiene_and_syntax():
    bad = 0
    for name in UNIVERSAL_SCRIPTS:
        p = os.path.join(SCRIPTS_DIR, name)
        with open(p, "rb") as f:
            raw = f.read()
        if b"\r\n" in raw:
            print(f"FAIL CRLF (read-only check): {name}")
            bad += 1
        if raw.startswith(b"\xef\xbb\xbf"):
            print(f"FAIL BOM: {name}")
            bad += 1
        lines = raw.decode("utf-8").splitlines()
        if any(ln.endswith((" ", "\t")) for ln in lines):
            print(f"FAIL trailing space: {name}")
            bad += 1
        rc = subprocess.run([BASH, "-n", to_posix(p)], capture_output=True, text=True)
        if rc.returncode != 0:
            print(f"FAIL bash -n {name}: {rc.stderr}")
            bad += 1
    p_mon = os.path.join(OP12_DIR, "op12_mon_probe")
    checked_mon = False
    if os.path.exists(p_mon):
        checked_mon = True
        with open(p_mon, "rb") as f:
            raw = f.read()
        if b"\r\n" in raw or raw.startswith(b"\xef\xbb\xbf"):
            print("FAIL op12_mon_probe hygiene")
            bad += 1
        rc = subprocess.run([BASH, "-n", to_posix(p_mon)], capture_output=True, text=True)
        if rc.returncode != 0:
            print(f"FAIL bash -n op12_mon_probe: {rc.stderr}")
            bad += 1
    assert bad == 0, f"hygiene/syntax errors: {bad}"
    suffix = " + op12_mon_probe" if checked_mon else " (op12_mon_probe absent, skipped)"
    print(f"[PASS] Read-only hygiene + bash -n passed for all {len(UNIVERSAL_SCRIPTS)} universal scripts{suffix}")


def make_exec(path: str, content: str):
    with open(path, "wb") as f:
        f.write(content.replace("\r\n", "\n").encode("utf-8"))
    os.chmod(path, 0o755)


def run_sh(script_path: str, args: list, env_extra: dict):
    env = os.environ.copy()
    env.update(env_extra)
    p = subprocess.run([BASH, to_posix(script_path)] + args, env=env, capture_output=True, text=True, timeout=20)
    return p.returncode, p.stdout, p.stderr


def run_lib(lib_posix: str, env_extra: dict, body: str):
    prelude = (
        "_is_prod=0\n"
        "export EDGENODE_TEST_MODE=1\n"
        f"PROC_DIR={shlex.quote(env_extra['EDGENODE_PROC_DIR'])}\n"
        f"BB={shlex.quote(env_extra['EDGENODE_BB'])}\n"
        f". {shlex.quote(lib_posix)}\n"
    )
    env = os.environ.copy()
    env.update(env_extra)
    p = subprocess.run([BASH, "-c", prelude + body], env=env, capture_output=True, text=True, timeout=20)
    return p.returncode, p.stdout, p.stderr


def make_mock_proc(proc_dir, pid, ticks, uid, cmdline, ppid=1, root_target=None, mnt_ns=None, socket_inodes=None, ignore_term=False):
    pdir = os.path.join(proc_dir, str(pid))
    os.makedirs(os.path.join(pdir, "fd"), exist_ok=True)
    os.makedirs(os.path.join(pdir, "ns"), exist_ok=True)
    # /proc/<pid>/stat: 19 fields after ") " before field 22 (start_ticks = $20 after comm)
    fields = ["S"] + ["0"] * 18 + [str(ticks)] + ["0"] * 5
    with open(os.path.join(pdir, "stat"), "w", newline="\n") as f:
        f.write(f"{pid} (mock) {' '.join(fields)}\n")
    with open(os.path.join(pdir, "status"), "w", newline="\n") as f:
        f.write(f"Name:\tmock\nPPid:\t{ppid}\nUid:\t{uid}\t{uid}\t{uid}\t{uid}\n")
    with open(os.path.join(pdir, "cmdline"), "wb") as f:
        f.write(cmdline.replace(" ", "\x00").encode("utf-8") + b"\x00")
    if root_target is not None:
        with open(os.path.join(pdir, "root"), "w", newline="\n") as f:
            f.write(root_target + "\n")
    if mnt_ns is not None:
        with open(os.path.join(pdir, "ns", "mnt"), "w", newline="\n") as f:
            f.write(mnt_ns + "\n")
    for idx, ino in enumerate(socket_inodes or [], start=3):
        with open(os.path.join(pdir, "fd", str(idx)), "w", newline="\n") as f:
            f.write(f"socket:[{ino}]\n")
    if ignore_term:
        with open(os.path.join(pdir, ".ignore_term"), "w", newline="\n") as f:
            f.write("1\n")


def write_tcp_listen(proc_dir, entries):
    """entries: list of (hex_ip_le, port_dec, inode)"""
    os.makedirs(os.path.join(proc_dir, "net"), exist_ok=True)
    lines = ["  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode"]
    for i, (ip_hex, port_dec, inode) in enumerate(entries):
        lines.append(f"   {i}: {ip_hex}:{port_dec:04X} 00000000:0000 0A 00000000:00000000 00:00000000 00000000     0        0 {inode} 1 0 0 0")
    with open(os.path.join(proc_dir, "net", "tcp"), "w", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    with open(os.path.join(proc_dir, "net", "tcp6"), "w", newline="\n") as f:
        f.write("  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n")


def run_synthetic_tests():
    tmp = tempfile.mkdtemp(prefix="edgenode_univ_test_")
    passed = 0
    failed = 0

    def check(cond, label, detail=""):
        nonlocal passed, failed
        if cond:
            passed += 1
            print(f"  [PASS] {label}")
        else:
            failed += 1
            print(f"  [FAIL] {label} {detail}")

    try:
        base = os.path.join(tmp, "base")
        mbin = os.path.join(tmp, "mockbin")
        proc = os.path.join(tmp, "proc")
        ws = os.path.join(tmp, "ws")
        lib_run = os.path.join(tmp, "lib_run")
        for d in [
            os.path.join(base, "bin"), os.path.join(base, "etc"),
            os.path.join(base, "run", "leases"), os.path.join(base, "log"),
            os.path.join(base, "syncthing"),
            os.path.join(base, "debian", "rootfs", "etc"),
            os.path.join(base, "debian", "rootfs", "usr", "sbin"),
            mbin, os.path.join(proc, "1", "ns"), os.path.join(proc, "self", "ns"),
            os.path.join(proc, "net"),
            os.path.join(ws, "shared"), os.path.join(ws, "obsidian_mirror"),
            os.path.join(ws, "media", "in"), os.path.join(ws, "media", "out"),
            lib_run,
        ]:
            os.makedirs(d, exist_ok=True)
        with open(os.path.join(base, ".managed"), "w", newline="\n") as f:
            f.write("2026-12-30\n")
        with open(os.path.join(base, "debian", "rootfs", "etc", "debian_version"), "w", newline="\n") as f:
            f.write("13.3\n")
        make_exec(os.path.join(base, "debian", "rootfs", "usr", "sbin", "sshd"), "#!/bin/sh\nexit 0\n")
        with open(os.path.join(proc, "uptime"), "w", newline="\n") as f:
            f.write("1234.56 0.0\n")
        with open(os.path.join(proc, "meminfo"), "w", newline="\n") as f:
            f.write("MemTotal: 8000000 kB\nMemAvailable: 4000000 kB\nSwapTotal: 0 kB\nSwapFree: 0 kB\n")
        with open(os.path.join(proc, "1", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026531840]\n")
        with open(os.path.join(proc, "self", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026531840]\n")
        with open(os.path.join(proc, "self", "mountinfo"), "w", newline="\n") as f:
            f.write("1 0 1:1 / / rw shared:1 - ext4 /dev/root rw\n")
        write_tcp_listen(proc, [])

        make_exec(os.path.join(mbin, "busybox"), """#!/bin/sh
cmd="$1"; shift
case "$cmd" in
  awk) exec awk "$@" ;;
  sed) exec sed "$@" ;;
  tr) exec tr "$@" ;;
  tac) exec tac "$@" ;;
  usleep) exit 0 ;;
  realpath)
    p="$1"
    if [ -d "$p" ]; then (cd "$p" && pwd -P); else echo "$p"; fi
    ;;
  readlink)
    if [ -f "$1" ]; then tr -d '\\r\\n' < "$1"; echo ""; else echo "${MOCK_READLINK:-}"; fi
    ;;
  mountpoint)
    [ "${MOCK_MOUNTPOINT_RC:-1}" = "0" ] && exit 0 || exit 1
    ;;
  mount)
    if [ "${MOCK_MOUNT_FAIL:-0}" = "1" ]; then exit 1; fi
    printf 'MOUNT:%s\\n' "$*" >> "${MOCK_MOUNT_LOG}"
    exit 0
    ;;
  mknod)
    exit 0
    ;;
  *) exec "$cmd" "$@" ;;
esac
""")
        make_exec(os.path.join(mbin, "ss"), """#!/bin/sh
printf '%s\\n' "${MOCK_SS_OUT:-}"
""")
        make_exec(os.path.join(mbin, "ip"), """#!/bin/sh
if [ "$*" = "-4 addr show tailscale0" ]; then
  printf '%s\\n' "${MOCK_IP_TS:-}"
elif [ "$*" = "-4 addr show ncm0" ]; then
  printf '%s\\n' "${MOCK_IP_NCM:-}"
fi
""")
        make_exec(os.path.join(mbin, "getprop"), """#!/bin/sh
if [ "$1" = "ro.build.version.release" ]; then echo "16"; else echo "SECRET-MODEL-CANARY"; fi
""")
        make_exec(os.path.join(mbin, "dumpsys"), "#!/bin/sh\necho ''\n")
        make_exec(os.path.join(mbin, "mount"), """#!/bin/sh
if [ "${MOCK_MOUNT_FAIL:-0}" = "1" ]; then exit 1; fi
printf 'MOUNT:%s\\n' "$*" >> "${MOCK_MOUNT_LOG}"
exit 0
""")
        make_exec(os.path.join(mbin, "umount"), """#!/bin/sh
printf 'UMOUNT:%s\\n' "$*" >> "${MOCK_MOUNT_LOG}"
exit 0
""")
        make_exec(os.path.join(base, "bin", "edgenode_perf"), "#!/bin/sh\necho 'perf: ok'\n")
        for s in UNIVERSAL_SCRIPTS:
            if s != "edgenode_perf":
                shutil.copyfile(os.path.join(SCRIPTS_DIR, s), os.path.join(base, "bin", s))
                os.chmod(os.path.join(base, "bin", s), 0o755)
        shutil.copyfile(os.path.join(mbin, "busybox"), os.path.join(base, "bin", "busybox"))
        os.chmod(os.path.join(base, "bin", "busybox"), 0o755)

        base_posix = to_posix(base)
        ws_posix = to_posix(ws)
        rootfs_posix = to_posix(os.path.join(base, "debian", "rootfs"))
        lib_posix = to_posix(os.path.join(base, "bin", "edgenode_lib.sh"))
        lib_run_posix = to_posix(lib_run)
        base_env = {
            "EDGENODE_TEST_MODE": "1",
            "EDGENODE_BASE": base_posix,
            "EDGENODE_PROC_DIR": to_posix(proc),
            "EDGENODE_BB": to_posix(os.path.join(base, "bin", "busybox")),
            "EDGENODE_WS": ws_posix,
            "PATH": mbin + os.pathsep + os.environ.get("PATH", ""),
            "MOCK_MOUNT_LOG": to_posix(os.path.join(tmp, "mount.log")),
        }

        # 1. Command dispatch & Shizuku sshd refusal
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_ctl"), ["sshd-start"], base_env)
        check(rc != 0, "shell_ctl_sshd_start_refused", f"rc={rc}")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_ctl"), ["sshd-stop"], base_env)
        check(rc != 0, "shell_ctl_sshd_stop_refused", f"rc={rc}")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_ctl"), ["bogus_action"], base_env)
        check(rc == 64, "shell_ctl_unknown_rc64", f"rc={rc}")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["bogus_action"], base_env)
        check(rc == 64, "root_ctl_unknown_rc64", f"rc={rc}")

        # 2. Foreign port occupant via /proc/net/tcp LISTEN inode -> start MUST fail
        write_tcp_listen(proc, [("0100007F", 18081, 99001), ("00000000", 8022, 99002)])
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_mon_ctl"), ["start"], base_env)
        check(rc != 0 and "occupied" in err, "mon_ctl_refuses_foreign_tcp_port", f"rc={rc} err={err}")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["sshd-start"], base_env)
        check(rc != 0 and "occupied" in err, "root_ctl_sshd_refuses_foreign_port", f"rc={rc} err={err}")
        write_tcp_listen(proc, [])

        # 3. Missing .meta file -> MUST fail closed (meta is mandatory, never optional!)
        make_mock_proc(proc, 41001, ticks=5555, uid=0, cmdline=f"busybox httpd -f -p 100.64.1.2:8088 -h {ws_posix}/shared", socket_inodes=[77001])
        with open(os.path.join(base, "run", "fileshare.pid"), "w", newline="\n") as f:
            f.write("41001\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["fileshare-stop"], base_env)
        check(rc != 0 and "unverified" in err and not os.path.exists(os.path.join(proc, "41001", ".signals")),
              "stop_refuses_missing_meta", f"rc={rc} err={err}")

        # 4. PID reuse (wrong ticks) -> MUST fail closed and send ZERO signal
        with open(os.path.join(base, "run", "fileshare.meta"), "w", newline="\n") as f:
            f.write(f"PID=41001\nTICKS=9999\nUID=0\nMATCH={ws_posix}/shared\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["fileshare-stop"], base_env)
        check(rc != 0 and "unverified" in err and not os.path.exists(os.path.join(proc, "41001", ".signals")),
              "stop_refuses_pid_reuse_ticks", f"rc={rc} err={err}")

        # 5. Wrong UID -> MUST fail closed
        with open(os.path.join(base, "run", "fileshare.meta"), "w", newline="\n") as f:
            f.write(f"PID=41001\nTICKS=5555\nUID=2000\nMATCH={ws_posix}/shared\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["fileshare-stop"], base_env)
        check(rc != 0 and "unverified" in err, "stop_refuses_uid_mismatch", f"rc={rc} err={err}")

        # 6. Stubborn process ignoring TERM -> stop MUST fail non-zero AND preserve pid/meta
        make_mock_proc(proc, 41002, ticks=6666, uid=0, cmdline=f"busybox httpd -f -p 100.64.1.2:8088 -h {ws_posix}/shared", ignore_term=True)
        with open(os.path.join(base, "run", "fileshare.pid"), "w", newline="\n") as f:
            f.write("41002\n")
        with open(os.path.join(base, "run", "fileshare.meta"), "w", newline="\n") as f:
            f.write(f"PID=41002\nTICKS=6666\nUID=0\nMATCH={ws_posix}/shared\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["fileshare-stop"], base_env)
        check(rc != 0 and "did not exit" in err and os.path.exists(os.path.join(base, "run", "fileshare.pid"))
              and os.path.exists(os.path.join(base, "run", "fileshare.meta")),
              "stop_preserves_meta_when_process_refuses_exit", f"rc={rc} err={err}")

        # 7. Exact verified managed process -> stop succeeds, sends TERM, removes pid/meta
        with open(os.path.join(base, "run", "fileshare.pid"), "w", newline="\n") as f:
            f.write("41001\n")
        with open(os.path.join(base, "run", "fileshare.meta"), "w", newline="\n") as f:
            f.write(f"PID=41001\nTICKS=5555\nUID=0\nMATCH={ws_posix}/shared\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["fileshare-stop"], base_env)
        check(rc == 0 and os.path.exists(os.path.join(proc, "41001", ".dead"))
              and not os.path.exists(os.path.join(base, "run", "fileshare.pid")),
              "stop_verified_managed_succeeds", f"rc={rc} out={out} err={err}")

        # 8. Socket inode ownership: verified managed SSHD (private ns + rootfs + :8022 socket) + Syncthing child worker (:8384)
        make_mock_proc(
            proc, 42001, ticks=7001, uid=0,
            cmdline="/usr/sbin/sshd -D -e -p 8022 -o PasswordAuthentication=no",
            root_target=rootfs_posix, mnt_ns="mnt:[4026539999]", socket_inodes=[88022],
        )
        with open(os.path.join(base, "run", "sshd.pid"), "w", newline="\n") as f:
            f.write("42001\n")
        with open(os.path.join(base, "run", "sshd.meta"), "w", newline="\n") as f:
            f.write(f"PID=42001\nTICKS=7001\nUID=0\nMATCH=/usr/sbin/sshd\nROOTFS={rootfs_posix}\nNS=mnt:[4026539999]\n")
        # Syncthing monitor PID 42010 spawns child PID 42011 owning socket 88384
        make_mock_proc(proc, 42010, ticks=7010, uid=0, cmdline=f"{base_posix}/bin/syncthing serve --home={base_posix}/syncthing")
        make_mock_proc(proc, 42011, ticks=7011, uid=0, ppid=42010, cmdline=f"{base_posix}/bin/syncthing serve --home={base_posix}/syncthing", socket_inodes=[88384])
        with open(os.path.join(base, "run", "syncthing.pid"), "w", newline="\n") as f:
            f.write("42010\n")
        with open(os.path.join(base, "run", "syncthing.meta"), "w", newline="\n") as f:
            f.write(f"PID=42010\nTICKS=7010\nUID=0\nMATCH=--home={base_posix}/syncthing\n")
        write_tcp_listen(proc, [("00000000", 8022, 88022), ("0100007F", 8384, 88384)])

        env_ts = dict(base_env, MOCK_IP_TS="    inet 100.64.99.201/32 scope global tailscale0", MOCK_IP_NCM="    inet 192.168.42.5/24")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_mon_probe"), [], env_ts)
        check(rc == 0, "mon_probe_rc0", f"rc={rc} err={err}")
        check("D_SSHD=42001" in out, "mon_probe_verifies_private_ns_sshd_and_socket", f"out={out}")
        check("D_SYNCTHING=42010" in out, "mon_probe_verifies_syncthing_child_socket", f"out={out}")
        check("DEB_MOUNTED=0" in out and "DEB_SHM=0" in out, "mon_probe_reports_zero_host_mounts")
        check("MODEL=" not in out and "SECRET-MODEL-CANARY" not in out, "mon_probe_no_model")
        check("TS_IP=" not in out and "100.64.99.201" not in out, "mon_probe_no_ts_ip")
        check("NCM0=" not in out and "192.168.42.5" not in out, "mon_probe_no_ncm0_ip")
        check("TS_UP=1" in out and "NCM0_UP=1" in out and "STACK=EDGENODE" in out, "mon_probe_booleans_ok")

        # 9. Foreign socket inode on :8022 (sshd PID does NOT own socket) -> probe MUST NOT report D_SSHD!
        write_tcp_listen(proc, [("00000000", 8022, 99999), ("0100007F", 8384, 88384)])
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_mon_probe"), [], env_ts)
        check("D_SSHD=\n" in out, "mon_probe_rejects_sshd_without_socket_ownership", f"out={out}")

        # 10. Host-ns sshd (ns/mnt == PID 1) -> MUST be rejected by probe and stop!
        with open(os.path.join(proc, "42001", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026531840]\n")
        write_tcp_listen(proc, [("00000000", 8022, 88022)])
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_mon_probe"), [], env_ts)
        check("D_SSHD=\n" in out, "mon_probe_rejects_host_ns_sshd", f"out={out}")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["sshd-stop"], env_ts)
        check(rc != 0 and "unverified" in err, "sshd_stop_rejects_host_ns_sshd", f"rc={rc} err={err}")
        # Restore private ns and verify clean sshd-stop
        with open(os.path.join(proc, "42001", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026539999]\n")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["sshd-stop"], env_ts)
        check(rc == 0 and os.path.exists(os.path.join(proc, "42001", ".dead")), "sshd_stop_private_ns_succeeds", f"rc={rc} err={err}")

        # 11. Shizuku probe privacy + degraded /proc/net/tcp handling
        write_tcp_listen(proc, [("0100007F", 8384, 88384)])
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_probe"), [], env_ts)
        check(rc == 0, "shell_probe_rc0", f"rc={rc} err={err}")
        check("MODEL=" not in out and "SECRET-MODEL-CANARY" not in out, "shell_probe_no_model")
        check("TS_IP=" not in out and "100.64.99.201" not in out, "shell_probe_no_ts_ip")
        check("DEB_VER=not installed" in out and "DEB_VER=proot" not in out, "shell_probe_honest_deb_ver")
        check("SHELL_TEMP=0" in out, "shell_probe_zero_when_sensor_missing")
        check("D_SYNCTHING=42010" in out, "shell_probe_verifies_syncthing_child_socket")
        # Remove /proc/net/tcp* to simulate Shizuku SELinux restriction -> degrades gracefully with ss
        os.remove(os.path.join(proc, "net", "tcp"))
        os.remove(os.path.join(proc, "net", "tcp6"))
        env_deg = dict(env_ts, MOCK_SS_OUT="LISTEN 0 128 127.0.0.1:8384 0.0.0.0:*")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_ctl"), ["syncthing-start"], env_deg)
        check(rc == 0 and "degraded" in err and "already running" in out, "shell_ctl_explicit_degradation_when_proc_net_restricted", f"rc={rc} out={out} err={err}")
        write_tcp_listen(proc, [])

        # 12. ctl status redacts Tailscale IP
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_ctl"), ["status"], env_ts)
        check(rc == 0 and "100.64.99.201" not in out and "tailscale0=up" in out, "root_ctl_status_redacts_ts_ip")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_shell_ctl"), ["status"], env_ts)
        check(rc == 0 and "100.64.99.201" not in out and "tailscale0=up" in out, "shell_ctl_status_redacts_ts_ip")

        # 13. edgenode_debian: on-demand private ns only; no bare mount/umount, refuses shared ns, refuses pre-existing mount, refuses mount fail, clean mount succeeds with zero owned.list
        for bad_arg in [[], ["unknown_subcmd"], ["mount"], ["umount"]]:
            rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), bad_arg, base_env)
            check(rc == 64, f"debian_refuses_{'_'.join(bad_arg) or 'noarg'}_rc64", f"rc={rc}")

        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), ["status"], base_env)
        check(rc == 0 and "mode=on_demand_private_ns" in out and "host_mounted=0" in out, "debian_status_on_demand", f"out={out}")

        # _mount_private in host shared ns -> refused
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), ["_mount_private"], base_env)
        check(rc != 0 and "private mount namespace" in err, "debian_refuses_host_shared_ns", f"rc={rc} err={err}")

        # _mount_private in private ns + pre-existing mount -> refused
        with open(os.path.join(proc, "self", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026539999]\n")
        with open(os.path.join(proc, "self", "mountinfo"), "w", newline="\n") as f:
            f.write("1 0 1:1 / / rw - ext4 /dev/root rw\n")
        os.makedirs(os.path.join(base, "debian", "rootfs", "proc"), exist_ok=True)
        env_premnt = dict(base_env, MOCK_MOUNTPOINT_RC="0")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), ["_mount_private"], env_premnt)
        check(rc != 0 and "pre-existing mount" in err, "debian_refuses_preexisting_mount", f"rc={rc} err={err}")

        # _mount_private in private ns + mount failure -> fail closed
        env_mfail = dict(base_env, MOCK_MOUNT_FAIL="1")
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), ["_mount_private"], env_mfail)
        check(rc != 0, "debian_mount_fail_closed", f"rc={rc}")

        # _mount_private in private ns -> succeeds cleanly with ZERO debian_owned.list
        rc, out, err = run_sh(os.path.join(base, "bin", "edgenode_debian"), ["_mount_private"], base_env)
        check(rc == 0 and not os.path.exists(os.path.join(base, "run", "debian_owned.list")),
              "debian_mount_private_ns_succeeds_no_owned_list", f"rc={rc} err={err}")

        # 14. op12_mon_probe strips legacy MODEL=/TS_IP=/NCM0= even from pre-existing boot cache (skipped if op12 absent)
        if os.path.exists(os.path.join(OP12_DIR, "op12_mon_probe")):
            op12_sb = os.path.join(tmp, "op12_sb")
            os.makedirs(os.path.join(op12_sb, "ap", "run"), exist_ok=True)
            with open(os.path.join(op12_sb, ".op12_test_harness"), "w") as f:
                f.write("1\n")
            with open(os.path.join(op12_sb, "boot_id"), "w", newline="\n") as f:
                f.write("boot-cache-1\n")
            with open(os.path.join(op12_sb, "clock"), "w", newline="\n") as f:
                f.write("5000\n")
            with open(os.path.join(op12_sb, "ap", "run", "op12-v43.sensors-v2"), "w", newline="\n") as f:
                f.write("boot-cache-1 - \nMODEL=PJD110-LEGACY-CACHE\nANDROID=16\n")
            with open(os.path.join(op12_sb, "ap", "run", "op12-v43.services"), "w", newline="\n") as f:
                f.write("boot-cache-1 4999\nTS_IP=100.64.88.77\nNCM0=192.168.42.99\nTS_UP=1\n")
            op12_env = dict(
                base_env,
                OP12_TEST_MODE="1",
                OP12_TEST_ROOT=to_posix(op12_sb),
                OP12_MOCK_BB=to_posix(os.path.join(base, "bin", "busybox")),
                OP12_MOCK_BOOT_ID_FILE=to_posix(os.path.join(op12_sb, "boot_id")),
                OP12_MOCK_CLOCK_FILE=to_posix(os.path.join(op12_sb, "clock")),
            )
            rc, out, err = run_sh(os.path.join(OP12_DIR, "op12_mon_probe"), [""], op12_env)
            check(rc == 0 and "PJD110-LEGACY-CACHE" not in out and "100.64.88.77" not in out and "192.168.42.99" not in out and "TS_UP=1" in out,
                  "op12_mon_probe_strips_legacy_cached_pii", f"rc={rc} err={err}")
        else:
            print("[SKIP] op12_mon_probe not present in this checkout")

        # 15. Direct edgenode_lib.sh synthetic tests: normal process (no ROOTFS/NS) write -> verify -> stop
        make_mock_proc(proc, 51001, ticks=1111, uid=2000, cmdline="busybox httpd -f -p 127.0.0.1:8088")
        svc_pid_f = os.path.join(lib_run, "svc.pid")
        svc_meta_f = os.path.join(lib_run, "svc.meta")
        rc, out, err = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/svc.pid")} {shlex.quote(lib_run_posix + "/svc.meta")} 51001 "httpd"'
        )
        meta_lines = open(svc_meta_f, "r").read().splitlines() if os.path.exists(svc_meta_f) else []
        pid_txt = open(svc_pid_f, "r").read() if os.path.exists(svc_pid_f) else ""
        check(
            rc == 0 and pid_txt == "51001\n" and meta_lines == ["PID=51001", "TICKS=1111", "UID=2000", "MATCH=httpd"],
            "lib_write_managed_normal_proc_succeeds",
            f"rc={rc} pid={pid_txt!r} meta={meta_lines} err={err}",
        )

        rc, out, err = run_lib(
            lib_posix, base_env,
            f'en_verify_managed {shlex.quote(lib_run_posix + "/svc.pid")} {shlex.quote(lib_run_posix + "/svc.meta")} "httpd"'
        )
        check(rc == 0, "lib_verify_managed_normal_proc_succeeds", f"rc={rc} err={err}")

        rc, out, err = run_lib(
            lib_posix, base_env,
            f'en_stop_managed {shlex.quote(lib_run_posix + "/svc.pid")} {shlex.quote(lib_run_posix + "/svc.meta")} "wrong_match" "svc" "test"'
        )
        check(
            rc != 0 and "unverified" in err
            and not os.path.exists(os.path.join(proc, "51001", ".signals"))
            and not os.path.exists(os.path.join(proc, "51001", ".dead"))
            and os.path.exists(svc_pid_f) and os.path.exists(svc_meta_f),
            "lib_stop_managed_normal_proc_refuses_mismatch_preserves_meta",
            f"rc={rc} err={err}",
        )

        rc, out, err = run_lib(
            lib_posix, base_env,
            f'en_stop_managed {shlex.quote(lib_run_posix + "/svc.pid")} {shlex.quote(lib_run_posix + "/svc.meta")} "httpd" "svc" "test"'
        )
        sigs_51001 = open(os.path.join(proc, "51001", ".signals")).read() if os.path.exists(os.path.join(proc, "51001", ".signals")) else ""
        check(
            rc == 0 and sigs_51001 == "TERM\n"
            and os.path.exists(os.path.join(proc, "51001", ".dead"))
            and not os.path.exists(svc_pid_f) and not os.path.exists(svc_meta_f),
            "lib_stop_managed_normal_proc_succeeds_term_and_cleans",
            f"rc={rc} sigs={sigs_51001!r} err={err}",
        )

        make_mock_proc(proc, 51002, ticks=1112, uid=0, cmdline="syncthing serve --home=/tmp/st", ignore_term=True)
        stub_pid_f = os.path.join(lib_run, "stub.pid")
        stub_meta_f = os.path.join(lib_run, "stub.meta")
        rc_w, _, err_w = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/stub.pid")} {shlex.quote(lib_run_posix + "/stub.meta")} 51002 "--home=/tmp/st"'
        )
        rc_s, _, err_s = run_lib(
            lib_posix, base_env,
            f'en_stop_managed {shlex.quote(lib_run_posix + "/stub.pid")} {shlex.quote(lib_run_posix + "/stub.meta")} "--home=/tmp/st" "syncthing" "test"'
        )
        sigs_51002 = open(os.path.join(proc, "51002", ".signals")).read() if os.path.exists(os.path.join(proc, "51002", ".signals")) else ""
        check(
            rc_w == 0 and rc_s != 0 and "did not exit" in err_s
            and sigs_51002.startswith("TERM\n")
            and os.path.exists(stub_pid_f) and os.path.exists(stub_meta_f),
            "lib_stop_managed_normal_proc_ignore_term_preserves_meta",
            f"rc_w={rc_w} rc_s={rc_s} err_s={err_s}",
        )

        rc_wf, _, _ = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/wfail.pid")} {shlex.quote(lib_run_posix + "/missing_dir/wfail.meta")} 51002 "--home=/tmp/st"'
        )
        check(
            rc_wf != 0 and not os.path.exists(os.path.join(lib_run, "wfail.pid")),
            "lib_write_managed_propagates_meta_write_failure",
            f"rc={rc_wf}",
        )

        # 16. Direct edgenode_lib.sh synthetic tests: SSH with ROOTFS + NS & wrong NS / PID1 NS rejections
        make_mock_proc(
            proc, 52001, ticks=2222, uid=0,
            cmdline="/usr/sbin/sshd -D -e -p 8022",
            root_target=rootfs_posix, mnt_ns="mnt:[4026538888]",
        )
        ssh_pid_f = os.path.join(lib_run, "ssh.pid")
        ssh_meta_f = os.path.join(lib_run, "ssh.meta")
        rc, _, err = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} 52001 "/usr/sbin/sshd" {shlex.quote(rootfs_posix)} "mnt:[4026538888]"'
        )
        ssh_meta_lines = open(ssh_meta_f, "r").read().splitlines() if os.path.exists(ssh_meta_f) else []
        rc_v, _, err_v = run_lib(
            lib_posix, base_env,
            f'en_verify_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} "/usr/sbin/sshd" {shlex.quote(rootfs_posix)}'
        )
        check(
            rc == 0 and rc_v == 0
            and ssh_meta_lines == ["PID=52001", "TICKS=2222", "UID=0", "MATCH=/usr/sbin/sshd", f"ROOTFS={rootfs_posix}", "NS=mnt:[4026538888]"],
            "lib_write_and_verify_ssh_rootfs_ns_succeeds",
            f"rc={rc} rc_v={rc_v} meta={ssh_meta_lines} err={err} err_v={err_v}",
        )

        # Mutate to wrong NS and PID 1 NS -> verify and stop MUST reject
        with open(os.path.join(proc, "52001", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026537777]\n")
        rc_vw, _, _ = run_lib(
            lib_posix, base_env,
            f'en_verify_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} "/usr/sbin/sshd" {shlex.quote(rootfs_posix)}'
        )
        with open(os.path.join(proc, "52001", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026531840]\n")
        rc_vp1, _, _ = run_lib(
            lib_posix, base_env,
            f'en_verify_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} "/usr/sbin/sshd" {shlex.quote(rootfs_posix)}'
        )
        rc_sp1, _, err_sp1 = run_lib(
            lib_posix, base_env,
            f'en_stop_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} "/usr/sbin/sshd" "sshd" "test" {shlex.quote(rootfs_posix)}'
        )
        check(
            rc_vw != 0 and rc_vp1 != 0 and rc_sp1 != 0 and "unverified" in err_sp1
            and not os.path.exists(os.path.join(proc, "52001", ".signals"))
            and os.path.exists(ssh_pid_f) and os.path.exists(ssh_meta_f),
            "lib_verify_and_stop_reject_wrong_and_pid1_ns",
            f"rc_vw={rc_vw} rc_vp1={rc_vp1} rc_sp1={rc_sp1}",
        )

        # Restore private NS and stop cleanly
        with open(os.path.join(proc, "52001", "ns", "mnt"), "w", newline="\n") as f:
            f.write("mnt:[4026538888]\n")
        rc_s, _, err_s = run_lib(
            lib_posix, base_env,
            f'en_stop_managed {shlex.quote(lib_run_posix + "/ssh.pid")} {shlex.quote(lib_run_posix + "/ssh.meta")} "/usr/sbin/sshd" "sshd" "test" {shlex.quote(rootfs_posix)}'
        )
        sigs_52001 = open(os.path.join(proc, "52001", ".signals")).read() if os.path.exists(os.path.join(proc, "52001", ".signals")) else ""
        check(
            rc_s == 0 and sigs_52001 == "TERM\n"
            and os.path.exists(os.path.join(proc, "52001", ".dead"))
            and not os.path.exists(ssh_pid_f) and not os.path.exists(ssh_meta_f),
            "lib_stop_ssh_rootfs_ns_succeeds",
            f"rc={rc_s} sigs={sigs_52001!r} err={err_s}",
        )

        make_mock_proc(proc, 52002, ticks=2223, uid=0, cmdline="/usr/sbin/sshd -D -p 8022", root_target=rootfs_posix, mnt_ns="mnt:[4026537777]")
        rc_wns, _, _ = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/badns.pid")} {shlex.quote(lib_run_posix + "/badns.meta")} 52002 "/usr/sbin/sshd" {shlex.quote(rootfs_posix)} "mnt:[4026538888]"'
        )
        check(
            rc_wns != 0 and not os.path.exists(os.path.join(lib_run, "badns.pid")),
            "lib_write_managed_rejects_wrong_ns",
            f"rc={rc_wns}",
        )

        make_mock_proc(proc, 52003, ticks=2224, uid=0, cmdline="/usr/sbin/sshd -D -p 8022", root_target=rootfs_posix, mnt_ns="mnt:[4026531840]")
        rc_wp1, _, _ = run_lib(
            lib_posix, base_env,
            f'en_write_managed {shlex.quote(lib_run_posix + "/p1ns.pid")} {shlex.quote(lib_run_posix + "/p1ns.meta")} 52003 "/usr/sbin/sshd" {shlex.quote(rootfs_posix)} "mnt:[4026531840]"'
        )
        check(
            rc_wp1 != 0 and not os.path.exists(os.path.join(lib_run, "p1ns.pid")),
            "lib_write_managed_rejects_pid1_ns",
            f"rc={rc_wp1}",
        )

        # 17. Direct edgenode_lib.sh synthetic tests: en_port_any_listener ss -ltn fallback when /proc/net/tcp* unreadable/missing
        os.remove(os.path.join(proc, "net", "tcp"))
        os.remove(os.path.join(proc, "net", "tcp6"))

        ss_hdr = "State Recv-Q Send-Q Local Address:Port Peer Address:Port Process\n"
        for label, ss_line in [
            ("lib_ss_any_hits_0000_8022", "LISTEN 0 128 0.0.0.0:8022 0.0.0.0:*"),
            ("lib_ss_any_hits_127_8022", "LISTEN 0 128 127.0.0.1:8022 0.0.0.0:*"),
            ("lib_ss_any_hits_ipv6_8022", "LISTEN 0 128 [::]:8022 [::]:*"),
            ("lib_ss_any_hits_star_8022", "LISTEN 0 128 *:8022 *:*"),
        ]:
            rc, _, err = run_lib(lib_posix, dict(base_env, MOCK_SS_OUT=ss_hdr + ss_line), "en_port_any_listener 8022 any")
            check(rc == 0, label, f"rc={rc} err={err}")

        for label, ss_line in [
            ("lib_ss_any_misses_port_80220", "LISTEN 0 128 0.0.0.0:80220 0.0.0.0:*"),
            ("lib_ss_any_misses_port_18022", "LISTEN 0 128 0.0.0.0:18022 0.0.0.0:*"),
            ("lib_ss_any_misses_non_listen_estab", "ESTAB 0 0 127.0.0.1:8022 127.0.0.1:51234"),
            ("lib_ss_any_misses_remote_port_only", "LISTEN 0 128 127.0.0.1:9999 10.0.0.2:8022"),
        ]:
            rc, _, err = run_lib(lib_posix, dict(base_env, MOCK_SS_OUT=ss_hdr + ss_line), "en_port_any_listener 8022 any")
            check(rc != 0, label, f"rc={rc} err={err}")

        rc_b_hit, _, _ = run_lib(lib_posix, dict(base_env, MOCK_SS_OUT=ss_hdr + "LISTEN 0 128 127.0.0.1:8022 0.0.0.0:*"), "en_port_any_listener 8022 127.0.0.1")
        rc_b_miss, _, _ = run_lib(lib_posix, dict(base_env, MOCK_SS_OUT=ss_hdr + "LISTEN 0 128 0.0.0.0:8022 0.0.0.0:*"), "en_port_any_listener 8022 127.0.0.1")
        check(rc_b_hit == 0 and rc_b_miss != 0, "lib_ss_specific_bind_127_only", f"hit={rc_b_hit} miss={rc_b_miss}")

        # Root gate: missing /proc/net/tcp* + matching ss LISTEN MUST NOT verify socket ownership or claim D_SSHD
        make_mock_proc(
            proc, 52005, ticks=2225, uid=0,
            cmdline="/usr/sbin/sshd -D -e -p 8022",
            root_target=rootfs_posix, mnt_ns="mnt:[4026538888]", socket_inodes=[88022],
        )
        with open(os.path.join(base, "run", "sshd.pid"), "w", newline="\n") as f:
            f.write("52005\n")
        with open(os.path.join(base, "run", "sshd.meta"), "w", newline="\n") as f:
            f.write(f"PID=52005\nTICKS=2225\nUID=0\nMATCH=/usr/sbin/sshd\nROOTFS={rootfs_posix}\nNS=mnt:[4026538888]\n")
        env_ss_only = dict(env_ts, MOCK_SS_OUT=ss_hdr + "LISTEN 0 128 0.0.0.0:8022 0.0.0.0:*")
        rc_own, _, _ = run_lib(lib_posix, env_ss_only, "en_pid_owns_socket 52005 8022 any 0")
        rc_mp, out_mp, _ = run_sh(os.path.join(base, "bin", "edgenode_mon_probe"), [], env_ss_only)
        check(
            rc_own == 2 and rc_mp == 0 and "D_SSHD=\n" in out_mp,
            "root_gate_refuses_identity_claim_from_ss_only",
            f"rc_own={rc_own} rc_mp={rc_mp} out={out_mp}",
        )
        write_tcp_listen(proc, [])

        print(f"UNIVERSAL_SYNTHETIC_SUMMARY: passed={passed} failed={failed}")
        assert failed == 0
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    check_hygiene_and_syntax()
    run_synthetic_tests()
