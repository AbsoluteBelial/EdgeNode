package com.op12.workstation.data;

import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

public final class TelemetryRepository {
    private static final String LOOPBACK_STATUS_URL = "http://127.0.0.1:18081/status";
    private static final int CONNECT_TIMEOUT_MS = 1200;
    private static final int READ_TIMEOUT_MS = 4000;
    private static final long DEFAULT_SU_TIMEOUT_SEC = 10L;
    private static final long LONG_SU_TIMEOUT_SEC = 35L;
    private static final int MAX_OUTPUT_BYTES = 16384;

    private static final String TERMUX_ENV =
            "PREFIX=/data/data/com.termux/files/usr "
            + "HOME=/data/data/com.termux/files/home "
            + "PATH=/data/data/com.termux/files/usr/bin:/system/bin:$PATH "
            + "TMPDIR=/data/data/com.termux/files/usr/tmp "
            + "LD_PRELOAD=/data/data/com.termux/files/usr/lib/libtermux-exec.so ";

    public static final class ActionResult {
        public final boolean ok;
        public final String message;

        public ActionResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private final byte[] ioBuf = new byte[4096];

    private static String resolveAllowedCommand(String actionKey) {
        String ctl = RuntimeLocator.ctlBin();
        String deb = RuntimeLocator.debianBin();
        return switch (actionKey) {
            case "perf:daily" -> ctl + " unlock && " + ctl + " daily";
            case "perf:workstation" -> ctl + " lock workstation";
            case "perf:powersave" -> ctl + " lock powersave";
            case "perf:unlock" -> ctl + " unlock";
            case "usb:reset" -> ctl + " usb-charge";

            case "svc:fileshare-start" -> ctl + " fileshare-start";
            case "svc:fileshare-stop" -> ctl + " fileshare-stop";
            case "svc:sshd-start" -> ctl + " sshd-start";
            case "svc:sshd-stop" -> ctl + " sshd-stop";
            case "svc:sshd-restart" -> ctl + " sshd-stop && " + ctl + " sshd-start";
            case "svc:syncthing-start" -> ctl + " syncthing-start";
            case "svc:syncthing-stop" -> ctl + " syncthing-stop";
            case "svc:syncthing-restart" -> ctl + " syncthing-stop && " + ctl + " syncthing-start";
            case "svc:auto-start" -> ctl + " auto-start";
            case "svc:auto-stop" -> ctl + " auto-stop";

            case "deb:mount" -> deb + " mount && " + deb + " status";
            case "deb:umount" -> deb + " umount && " + deb + " status";
            case "deb:sysinfo" -> deb + " exec 'echo Debian $(cat /etc/debian_version) $(uname -m) CPU=$(nproc); free -h; df -h /mnt/workstation /dev/shm'";
            case "deb:ls-obsidian" -> deb + " exec 'ls -la /mnt/obsidian | head -n 30'";
            case "deb:py-test" -> deb + " exec 'python3 --version && python3 -c \"import platform,os; print(\\\"Arch:\\\", platform.machine(), \\\"Cores:\\\", os.cpu_count())\"'";
            case "deb:ls-ws" -> deb + " exec 'ls -lh /mnt/workstation /mnt/workstation/media/in /mnt/workstation/media/out'";
            case "deb:net" -> deb + " exec 'ip -br addr show up 2>/dev/null; echo \"--- LISTEN ---\"; ss -tln 2>/dev/null | head -n 14'";
            case "deb:apt-update" -> deb + " exec 'apt-get update'";

            case "obs:recent-notes" -> "find /sdcard/Workstation/obsidian_mirror -type f -name '*.md' -exec ls -lt {} + 2>/dev/null | head -n 12";
            case "fileshare:list" -> "ls -lh /sdcard/Workstation/shared 2>/dev/null || echo '(empty)'";
            case "media:list" -> "echo '=== media/in ==='; ls -lh /sdcard/Workstation/media/in 2>/dev/null; echo '=== media/out ==='; ls -lh /sdcard/Workstation/media/out 2>/dev/null";
            case "media:batch-hevc" -> ctl + " lease-acquire transcode; TUID=$(stat -c %u /data/data/com.termux 2>/dev/null || echo 10484); "
                    + "su -g \"$TUID\" -G 3003 -G 1023 -G 1028 -G 1077 -G 9997 \"$TUID\" -c '"
                    + TERMUX_ENV + "/data/data/com.termux/files/home/workstation/bin/op12-transcode --batch --codec hevc --bitrate 8M --scale 1080p'; rc=$?; "
                    + ctl + " lease-release transcode; exit $rc";

            case "sys:doctor" -> ctl + " status";
            case "sys:top" -> "echo '=== TOP CPU ==='; top -b -n 1 -m 10 -s 2 -o PID,%CPU,RES,NAME 2>/dev/null | head -n 16; echo '=== LISTEN PORTS ==='; ss -tln 2>/dev/null | head -n 12";
            case "log:auto" -> "tail -n 18 " + RuntimeLocator.autoLogPath() + " 2>/dev/null || echo 'No scheduler log'";
            case "log:guard" -> "tail -n 18 " + RuntimeLocator.guardLogPath() + " 2>/dev/null || echo 'No thermal log'";
            case "log:syncthing" -> "tail -n 16 " + RuntimeLocator.syncthingLogPath() + " 2>/dev/null || echo 'No syncthing log'";
            default -> null;
        };
    }

    public TelemetrySnapshot fetchSnapshot() throws IOException {
        long now = System.currentTimeMillis();
        IOException loopbackErr = null;
        try {
            String raw = fetchLoopback();
            if (!raw.isEmpty()) {
                return TelemetryParser.parse(raw, "loopback:18081", now);
            }
        } catch (IOException ex) {
            loopbackErr = ex;
        }

        SuResult suRes = runSuCommand(RuntimeLocator.probeBin(), DEFAULT_SU_TIMEOUT_SEC);
        if (suRes.ok && !suRes.output.isEmpty()) {
            return TelemetryParser.parse(suRes.output, "su-direct", now);
        }

        String detail = loopbackErr != null ? loopbackErr.getMessage() : "Empty payload";
        throw new IOException(I18n.t("遥测桥接 (127.0.0.1:18081) 离线：", "Telemetry bridge offline: ") + detail);
    }

    public boolean probeRootAccess() {
        SuResult res = runSuCommand("id", 5L);
        return res.ok && res.output.contains("uid=0");
    }

    public ActionResult runRawRoot(String command, long timeoutSec) {
        SuResult res = runSuCommand(command, timeoutSec);
        return new ActionResult(res.ok, res.output);
    }

    public ActionResult executeAllowedAction(String actionKey) {
        String cmd = resolveAllowedCommand(actionKey);
        if (cmd == null) {
            return new ActionResult(false, I18n.t("拒绝非白名单指令：", "Blocked non-allowlisted action: ") + actionKey);
        }
        long timeout = ("deb:apt-update".equals(actionKey) || "media:batch-hevc".equals(actionKey)
                || "svc:syncthing-restart".equals(actionKey))
                ? LONG_SU_TIMEOUT_SEC
                : DEFAULT_SU_TIMEOUT_SEC;
        SuResult res = runSuCommand(cmd, timeout);
        if (!res.ok) {
            String hint = res.output.isEmpty()
                    ? I18n.t("未获取 Root 授权或命令超时", "Root denied or command timed out")
                    : res.output;
            return new ActionResult(false, hint);
        }
        String trimmed = res.output.trim();
        return new ActionResult(true, trimmed.isEmpty() ? ("OK: " + actionKey) : trimmed);
    }

    public ActionResult executeDebianCustomCommand(String userCommand) {
        String trimmed = userCommand == null ? "" : userCommand.trim();
        if (trimmed.isEmpty()) {
            return new ActionResult(false, I18n.t("请输入 Debian 命令", "Enter a Debian command"));
        }
        String b64 = Base64.getEncoder().encodeToString(trimmed.getBytes(StandardCharsets.UTF_8));
        String wrapped = RuntimeLocator.debianBin() + " exec \"echo '" + b64 + "' | base64 -d | sh\"";
        SuResult res = runSuCommand(wrapped, LONG_SU_TIMEOUT_SEC);
        if (!res.ok) {
            String msg = res.output.isEmpty()
                    ? I18n.t("执行失败（请确认 Root 已授权）", "Execution failed (verify Root grant)")
                    : res.output;
            return new ActionResult(false, msg);
        }
        String out = res.output.trim();
        return new ActionResult(true, out.isEmpty() ? I18n.t("(执行成功，无输出)", "(Succeeded with no output)") : out);
    }

    private String fetchLoopback() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(LOOPBACK_STATUS_URL).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            return readStreamFast(conn.getInputStream(), ioBuf).trim();
        } finally {
            conn.disconnect();
        }
    }

    private static SuResult runSuCommand(String command, long timeoutSec) {
        Process proc = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", command);
            pb.redirectErrorStream(true);
            proc = pb.start();
            final InputStream in = proc.getInputStream();
            final String[] holder = new String[]{""};
            Thread reader = new Thread(() -> {
                try {
                    holder[0] = readStreamFast(in, new byte[2048]);
                } catch (IOException ignored) {
                }
            }, "edgenode-su-io");
            reader.setDaemon(true);
            reader.start();

            boolean done = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!done) {
                proc.destroyForcibly();
                reader.join(500L);
                String partial = holder[0].trim();
                String msg = I18n.t("超时 (" + timeoutSec + "s，已自动终止)", "Timed out (" + timeoutSec + "s, terminated)");
                return new SuResult(false, partial.isEmpty() ? msg : (partial + "\n" + msg));
            }
            reader.join(1000L);
            return new SuResult(proc.exitValue() == 0, holder[0].trim());
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new SuResult(false, "");
        } finally {
            if (proc != null) {
                proc.destroy();
            }
        }
    }

    private static String readStreamFast(InputStream in, byte[] buf) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(2048);
        try (InputStream s = in) {
            int n;
            while ((n = s.read(buf)) != -1) {
                int remaining = MAX_OUTPUT_BYTES - out.size();
                if (remaining > 0) {
                    out.write(buf, 0, Math.min(n, remaining));
                }
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static final class SuResult {
        final boolean ok;
        final String output;

        SuResult(boolean ok, String output) {
            this.ok = ok;
            this.output = output;
        }
    }
}
