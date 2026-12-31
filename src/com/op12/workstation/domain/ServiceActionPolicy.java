package com.op12.workstation.domain;

import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;

/**
 * Pure-Java action gate shared across UI, MonitorController, and TelemetryRepository.
 * Keep zero android.* dependencies so every stack/privilege/state matrix stays unit-testable on JDK 17.
 */
public final class ServiceActionPolicy {
    private ServiceActionPolicy() {}

    public static final class Decision {
        public final boolean allowed;
        public final boolean confirmRequired;
        public final String reason;

        private Decision(boolean allowed, boolean confirmRequired, String reason) {
            this.allowed = allowed;
            this.confirmRequired = confirmRequired;
            this.reason = reason == null ? "" : reason;
        }

        public static Decision allow(boolean confirmRequired) {
            return new Decision(true, confirmRequired, "");
        }

        public static Decision deny(String reason) {
            return new Decision(false, false, reason);
        }
    }

    /** Returns canonical IPv4 only when snapshot service telemetry is fresh and IP is a strict non-zero IPv4. */
    public static String meshIp(TelemetrySnapshot s) {
        if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
            return "";
        }
        return normalizeIpv4(s.tailscaleIp);
    }

    /** Strict canonical IPv4 check (4 decimal octets 0..255, no leading zeros, no 0.0.0.0, no whitespace/injection). */
    public static String normalizeIpv4(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.trim();
        if (t.isEmpty() || t.length() > 15) {
            return "";
        }
        int dots = 0;
        int partStart = 0;
        int nonZeroOctets = 0;
        for (int i = 0; i <= t.length(); i++) {
            boolean end = (i == t.length());
            char c = end ? '.' : t.charAt(i);
            if (c == '.') {
                int len = i - partStart;
                if (len < 1 || len > 3) {
                    return "";
                }
                if (len > 1 && t.charAt(partStart) == '0') {
                    return "";
                }
                int val = 0;
                for (int j = partStart; j < i; j++) {
                    char d = t.charAt(j);
                    if (d < '0' || d > '9') {
                        return "";
                    }
                    val = val * 10 + (d - '0');
                }
                if (val > 255) {
                    return "";
                }
                if (val > 0) {
                    nonZeroOctets++;
                }
                if (!end) {
                    dots++;
                    if (dots > 3) {
                        return "";
                    }
                }
                partStart = i + 1;
            } else if (c < '0' || c > '9') {
                return "";
            }
        }
        if (dots != 3 || nonZeroOctets == 0) {
            return "";
        }
        return t;
    }

    /** Stack for read-only display/hints: falls back to snapshot reportedStack when detected is NONE, NONE on conflict. */
    public static StackMode displayStack(StackMode detected, TelemetrySnapshot s) {
        StackMode det = detected == null ? StackMode.NONE : detected;
        StackMode rep = (s == null || s.reportedStack == null) ? StackMode.NONE : s.reportedStack;
        if (det != StackMode.NONE) {
            if (rep != StackMode.NONE && rep != det) {
                return StackMode.NONE;
            }
            return det;
        }
        return rep;
    }

    /** Stack for privileged execution: never upgrades detected=NONE from telemetry; denies on stack conflict. */
    public static StackMode authorizedWriteStack(StackMode detected, TelemetrySnapshot s) {
        StackMode det = detected == null ? StackMode.NONE : detected;
        if (det == StackMode.NONE) {
            return StackMode.NONE;
        }
        StackMode rep = (s == null || s.reportedStack == null) ? StackMode.NONE : s.reportedStack;
        if (rep != StackMode.NONE && rep != det) {
            return StackMode.NONE;
        }
        return det;
    }

    public static boolean hasStackConflict(StackMode detected, TelemetrySnapshot s) {
        StackMode det = detected == null ? StackMode.NONE : detected;
        StackMode rep = (s == null || s.reportedStack == null) ? StackMode.NONE : s.reportedStack;
        return det != StackMode.NONE && rep != StackMode.NONE && det != rep;
    }

    public static boolean isOp12OnlyAction(String actionKey) {
        if (actionKey == null) return false;
        return actionKey.startsWith("watch:")
                || actionKey.startsWith("tcq:")
                || actionKey.startsWith("deb:task-")
                || "deb:notes-clear".equals(actionKey)
                || "deb:media-report".equals(actionKey)
                || "sys:endurance".equals(actionKey);
    }

    public static boolean isDebianHostExecAction(String actionKey) {
        if (actionKey == null) return false;
        return switch (actionKey) {
            case "deb:sysinfo", "deb:ls-obsidian", "deb:py-test",
                    "deb:ls-ws", "deb:net", "deb:apt-update", "deb:exec" -> true;
            default -> false;
        };
    }

    public static boolean isDebianHostAction(String actionKey) {
        if (actionKey == null) return false;
        return "deb:doctor".equals(actionKey)
                || "deb:mount".equals(actionKey)
                || "deb:mount-core".equals(actionKey)
                || "deb:umount".equals(actionKey)
                || isDebianHostExecAction(actionKey);
    }

    public static boolean isDisruptiveAction(String actionKey) {
        if (actionKey == null) return false;
        return "svc:sshd-stop".equals(actionKey)
                || "svc:syncthing-stop".equals(actionKey)
                || "svc:auto-stop".equals(actionKey)
                || "deb:umount".equals(actionKey);
    }

    /**
     * Pure-Java Debian command resolver bound to a single captured StackMode so repository execution
     * cannot silently fall through to legacy op12_debian or universal enter|* interactive chroot.
     */
    public static String resolveDebianCommand(String actionKey, StackMode stack, String debianBin) {
        return resolveDebianCommand(actionKey, stack, debianBin, false);
    }

    /**
     * Private-namespace-aware Debian command resolver.
     * Legacy OP12 controllers (privateNsCapable=false) remain strictly fail-closed on mount/umount.
     */
    public static String resolveDebianCommand(
            String actionKey, StackMode stack, String debianBin, boolean privateNsCapable) {
        if (actionKey == null || stack == null || debianBin == null || debianBin.isEmpty()) {
            return null;
        }
        if (stack != StackMode.LEGACY_OP12 && stack != StackMode.EDGENODE) {
            return null;
        }
        if (stack == StackMode.LEGACY_OP12) {
            if (!privateNsCapable) {
                return switch (actionKey) {
                    // F05.1 host mount-ownership continuity is not closed on legacy host-ns op12_debian.
                    case "deb:mount", "deb:mount-core", "deb:umount" -> null;
                    default -> resolveDebianCommand(actionKey, stack, debianBin, true);
                };
            }
            return switch (actionKey) {
                case "deb:doctor" -> debianBin + " doctor";
                case "deb:mount" -> debianBin + " mount && " + debianBin + " status-refresh";
                case "deb:mount-core" -> debianBin + " mount --core-only && " + debianBin + " status-refresh";
                case "deb:umount" -> debianBin + " umount && " + debianBin + " status-refresh";
                case "deb:sysinfo" -> debianBin + " exec 'echo Debian $(cat /etc/debian_version) $(uname -m) CPU=$(nproc); free -h; df -h /mnt/workstation /dev/shm'";
                case "deb:ls-obsidian" -> debianBin + " exec 'ls -la /mnt/obsidian | head -n 30'";
                case "deb:py-test" -> debianBin + " exec 'python3 --version && python3 -c \"import platform,os; print(\\\"Arch:\\\", platform.machine(), \\\"Cores:\\\", os.cpu_count())\"'";
                case "deb:ls-ws" -> debianBin + " exec 'ls -lh /mnt/workstation /mnt/workstation/media/in /mnt/workstation/media/out'";
                case "deb:net" -> debianBin + " exec 'ip -br addr show up 2>/dev/null; echo \"--- LISTEN ---\"; ss -tln 2>/dev/null | head -n 14'";
                case "deb:apt-update" -> debianBin + " exec 'apt-get update'";
                default -> null;
            };
        }
        // EDGENODE universal stack: on-demand private mount namespace per exec/enter (no host mount/umount).
        return switch (actionKey) {
            case "deb:doctor" -> debianBin + " status";
            case "deb:mount", "deb:mount-core", "deb:umount" -> null;
            case "deb:sysinfo" -> debianBin + " exec 'echo Debian $(cat /etc/debian_version) $(uname -m) CPU=$(nproc); free -h; df -h /mnt/workstation /dev/shm'";
            case "deb:ls-obsidian" -> debianBin + " exec 'ls -la /mnt/obsidian | head -n 30'";
            case "deb:py-test" -> debianBin + " exec 'python3 --version && python3 -c \"import platform,os; print(\\\"Arch:\\\", platform.machine(), \\\"Cores:\\\", os.cpu_count())\"'";
            case "deb:ls-ws" -> debianBin + " exec 'ls -lh /mnt/workstation /mnt/workstation/media/in /mnt/workstation/media/out'";
            case "deb:net" -> debianBin + " exec 'ip -br addr show up 2>/dev/null; echo \"--- LISTEN ---\"; ss -tln 2>/dev/null | head -n 14'";
            case "deb:apt-update" -> debianBin + " exec 'apt-get update'";
            default -> null;
        };
    }

    public static Decision evaluate(String actionKey, TelemetrySnapshot s, StackMode detected, PrivilegeMode mode) {
        if (actionKey == null || actionKey.isEmpty()) {
            return Decision.deny(I18n.t("无效操作指令", "Invalid action"));
        }
        PrivilegeMode priv = mode == null ? PrivilegeMode.NONE : mode;
        if (!priv.hasShell()) {
            return Decision.deny(I18n.t("当前为只读模式，需 Root 或 Shizuku 授权", "Read-only mode; Root or Shizuku required"));
        }
        if (priv == PrivilegeMode.SHIZUKU && BootstrapPlan.requiresRootOnly(actionKey)) {
            return Decision.deny(I18n.t("当前为 Shizuku 免 Root 模式，此操作需 Root 权限", "Root required (unavailable in Shizuku mode)"));
        }
        if (hasStackConflict(detected, s)) {
            return Decision.deny(I18n.t("运行栈识别与遥测冲突，已拒绝执行", "Runtime stack mismatch; action blocked"));
        }
        StackMode stack = authorizedWriteStack(detected, s);
        if (stack == StackMode.NONE) {
            return Decision.deny(I18n.t("请先完成运行环境检测", "Runtime stack not detected"));
        }

        if (stack == StackMode.SHIZUKU_SHELL && BootstrapPlan.requiresRootOnly(actionKey)) {
            return Decision.deny(I18n.t("Shizuku 栈不支持此 Root 操作", "Action unavailable on Shizuku runtime"));
        }

        if (isOp12OnlyAction(actionKey)) {
            if (stack != StackMode.LEGACY_OP12 || !priv.hasRoot()) {
                return Decision.deny(I18n.t("该能力需要专用工作站运行栈与 Root 权限", "Requires dedicated workstation runtime with Root"));
            }
            if ("deb:task-selftest".equals(actionKey) && s != null && s.metrics != null) {
                if (s.metrics.debian != null && "ABSENT".equals(s.metrics.debian.state)) {
                    return Decision.deny(I18n.t("Debian 环境未安装", "Debian rootfs absent"));
                }
                if (s.metrics.debianTasks != null && !s.metrics.debianTasks.capable) {
                    return Decision.deny(I18n.t("未检测到受控任务引擎", "Task engine unavailable"));
                }
            }
            return Decision.allow(false);
        }

        if ("svc:fileshare-start".equals(actionKey)) {
            if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
                return Decision.deny(I18n.t("服务遥测未就绪或已过期，请先刷新", "Service telemetry stale; refresh first"));
            }
            if (s.fileshareRunning) {
                return Decision.deny(I18n.t("文件网关已在运行", "File gateway already running"));
            }
            if (meshIp(s).isEmpty()) {
                return Decision.deny(I18n.t("未检测到有效 Tailscale IPv4，三栈均拒绝开启文件网关",
                        "No valid Tailscale IPv4; cannot start file gateway"));
            }
            return Decision.allow(false);
        }

        if ("svc:fileshare-stop".equals(actionKey)) {
            if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
                return Decision.deny(I18n.t("服务遥测未就绪或已过期，请先刷新", "Service telemetry stale; refresh first"));
            }
            if (!s.fileshareRunning) {
                return Decision.deny(I18n.t("文件网关当前未运行", "File gateway is not running"));
            }
            // Stopping a running gateway remains allowed even after Tailscale IP drops.
            return Decision.allow(false);
        }

        if (isDebianHostAction(actionKey)) {
            return evaluateDebianHost(actionKey, s, stack, priv);
        }

        return Decision.allow(isDisruptiveAction(actionKey));
    }

    private static Decision evaluateDebianHost(String actionKey, TelemetrySnapshot s, StackMode stack, PrivilegeMode priv) {
        if (!priv.hasRoot()) {
            return Decision.deny(I18n.t("Debian 容器操作需要 Root 权限", "Debian host actions require Root"));
        }
        if (stack != StackMode.LEGACY_OP12 && stack != StackMode.EDGENODE) {
            return Decision.deny(I18n.t("当前运行栈不支持原生 Debian 宿主操作", "Native Debian host unsupported on this stack"));
        }
        if ("deb:doctor".equals(actionKey)) {
            return Decision.allow(false);
        }

        if (stack == StackMode.LEGACY_OP12) {
            DebianStatus d = (s != null && s.metrics != null) ? s.metrics.debian : null;
            boolean privNs = d != null && d.capable && d.privateNsCapable;
            if ("deb:umount".equals(actionKey)) {
                if (!privNs) {
                    return Decision.deny(I18n.t("专机 F05.1 挂载归属保护尚未闭环，已禁止从 App 卸载",
                            "Blocked on OP12: F05.1 mount-ownership protection is open"));
                }
                if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
                    return Decision.deny(I18n.t("服务遥测已过期，请刷新后再卸载", "Telemetry stale; refresh before unmount"));
                }
                if (!"private_holder".equals(d.nsMode)) {
                    return Decision.deny(I18n.t("当前非私有挂载空间持有实例，拒绝自动卸载",
                            "Not mounted in private namespace holder; unmount blocked"));
                }
                if ((!"READY".equals(d.state) && !"PARTIAL".equals(d.state))
                        || d.activeProcs != 0 || !"ok".equals(d.ownership)) {
                    return Decision.deny(I18n.t("存在活跃会话或异常挂载状态，禁止卸载",
                            "Active sessions or abnormal mount state; unmount blocked"));
                }
                return Decision.allow(true);
            }
            if ("deb:mount".equals(actionKey) || "deb:mount-core".equals(actionKey)) {
                if (!privNs) {
                    return Decision.deny(I18n.t("专机 F05.1 保护期禁止从 App 手动挂载，请使用只读体检或独立受控任务",
                            "Blocked on OP12 during F05.1 protection; use read-only doctor or isolated tasks"));
                }
                if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
                    return Decision.deny(I18n.t("服务遥测已过期，请刷新后再挂载", "Telemetry stale; refresh before mount"));
                }
                if ("ABSENT".equals(d.state)) {
                    return Decision.deny(I18n.t("Debian 环境未安装", "Debian rootfs absent"));
                }
                if ("WAIT_UNLOCK".equals(d.state)) {
                    return Decision.deny(I18n.t("请先完成开机首次解锁共享存储后再挂载", "Unlock device storage before mounting"));
                }
                if ("ERROR".equals(d.state) || "UNVERIFIED".equals(d.state)) {
                    return Decision.deny(I18n.t("挂载状态异常或未核验，请先运行只读体检", "Mount state error/unverified; run doctor first"));
                }
                if (!"ok".equals(d.ownership)) {
                    return Decision.deny(I18n.t("检测到非 ok 挂载归属，已阻止叠加挂载，请先诊断",
                            "Non-ok mount ownership detected; run doctor first"));
                }
                if ("deb:mount-core".equals(actionKey) && d.coreReady) {
                    return Decision.deny(I18n.t("核心环境已挂载", "Core environment already mounted"));
                }
                if ("deb:mount".equals(actionKey) && d.coreReady && d.workspaceReady && d.vaultReady) {
                    return Decision.deny(I18n.t("Debian 7 项挂载已全部就绪", "All 7 Debian mounts already ready"));
                }
                return Decision.allow(false);
            }
            // Snapshot gate prevents accidental implicit host mount by op12_debian exec from App;
            // it does not replace backend atomic mount-ownership protection.
            if (s == null || s.metrics == null || !s.metrics.servicesFresh) {
                return Decision.deny(I18n.t("Debian 状态未核验或已过期，禁止执行会隐式挂载的宿主命令",
                        "Debian status stale/missing; host exec blocked to avoid implicit mount"));
            }
            if (d == null || !d.capable) {
                return Decision.deny(I18n.t("缺少结构化挂载证据，禁止执行专机宿主命令",
                        "Unstructured legacy Debian state; host exec blocked"));
            }
            if (!"READY".equals(d.state) || !d.coreReady || !d.workspaceReady || !d.vaultReady) {
                return Decision.deny(I18n.t("专机 Debian 未处于全挂载 READY 状态，已阻止隐式挂载",
                        "OP12 Debian not fully READY; blocked to prevent implicit mount"));
            }
            if (!"ok".equals(d.ownership)) {
                return Decision.deny(I18n.t("挂载归属非 ok，禁止执行宿主命令",
                        "Mount ownership is not ok; host exec blocked"));
            }
            return Decision.allow(false);
        }

        // EDGENODE universal Root stack: on-demand private mount namespace per exec/enter (no host mount/umount)
        if ("deb:mount".equals(actionKey) || "deb:mount-core".equals(actionKey) || "deb:umount".equals(actionKey)) {
            return Decision.deny(I18n.t("通用栈采用按需私有命名空间隔离（退出自动回收），无需手动挂卸宿主环境",
                    "Universal stack uses on-demand private namespaces (auto-reclaimed on exit); manual host mount/umount disabled"));
        }
        if (s != null && "not installed".equals(s.debianVersion)) {
            return Decision.deny(I18n.t("Debian 尚未部署", "Debian not installed"));
        }
        return Decision.allow(false);
    }
}
