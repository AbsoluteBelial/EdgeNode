package com.op12.workstation.domain;

import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.ServiceItem.Group;
import com.op12.workstation.model.ServiceItem.State;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class ServiceCatalogMapper {
    private ServiceCatalogMapper() {}

    public static String displayName(String id, TelemetrySnapshot s) {
        String debVer = (s != null && !s.debianVersion.isEmpty()) ? s.debianVersion : "13.3";
        return switch (id) {
            case "debian" -> I18n.t("Debian " + debVer + " 容器引擎", "Debian " + debVer + " Runtime");
            case "sshd" -> I18n.t("OpenSSH 安全终端", "OpenSSH Daemon");
            case "scrcpy" -> I18n.t("无线桌面串流引擎", "Display Stream (scrcpy)");
            case "syncthing" -> I18n.t("Syncthing 分布式同步", "Syncthing Mesh Sync");
            case "obsidian" -> I18n.t("Obsidian 知识库节点", "Obsidian Vault Node");
            case "fileshare" -> I18n.t("Tailscale 内网文件网关", "Tailscale File Gateway");
            case "mediacodec" -> I18n.t("MediaCodec 硬件转码", "MediaCodec Transcoder");
            case "op12_auto" -> I18n.t("自适应性能调度器", "Adaptive Profile Engine");
            case "guard" -> I18n.t("温控与限充守护 v1.4", "Thermal & Charge Guard");
            case "ai_inference" -> I18n.t("端侧推理引擎", "Edge Inference Engine");
            default -> id;
        };
    }

    public static List<ServiceItem> map(TelemetrySnapshot s) {
        if (s == null) {
            return Collections.emptyList();
        }
        List<ServiceItem> out = new ArrayList<>(10);
        addRuntime(out, s);
        addPipelines(out, s);
        addGovernance(out, s);
        if (!s.metrics.servicesFresh) {
            for (int i = 0; i < out.size(); i++) {
                ServiceItem item = out.get(i);
                switch (item.id) {
                    case "debian", "sshd", "scrcpy", "syncthing", "fileshare", "mediacodec" ->
                            out.set(i, new ServiceItem(item.id, item.group, item.name, I18n.t("待更新", "Pending"),
                                    State.IDLE, I18n.t("正在核对后台状态", "Refreshing status"), "", "", ""));
                    default -> { }
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    public static int countOnline(TelemetrySnapshot s) {
        if (s == null) return 0;
        int n = (s.metrics != null && s.metrics.vaultReady) ? 1 : 0;
        // Stale service telemetry must not inflate online count, while vault readiness stays gated by storageFresh.
        if (s.metrics != null && !s.metrics.servicesFresh) {
            return n;
        }
        boolean debOnline = (s.metrics != null && s.metrics.debian != null && s.metrics.debian.capable)
                ? s.metrics.debian.isMountedOnline()
                : s.debianMounted;
        if (debOnline) n++;
        if (s.sshdRunning) n++;
        if (s.isDesktopActive()) n++;
        if (s.syncthingRunning) n++;
        if (s.fileshareRunning) n++;
        if (s.ffmpegActive) n++;
        if (s.autoRunning) n++;
        if (s.guardRunning) n++;
        return n;
    }

    private static void addRuntime(List<ServiceItem> out, TelemetrySnapshot s) {
        DebianStatus deb = s.metrics.debian != null ? s.metrics.debian : DebianStatus.ABSENT;
        if (deb.capable) {
            State debState = switch (deb.state) {
                case "READY" -> State.RUNNING;
                case "BUSY" -> State.ACTIVE;
                case "PARTIAL", "ERROR" -> State.ALERT;
                case "ABSENT" -> State.STOPPED;
                default -> State.IDLE;
            };
            String debDetail = String.format(Locale.US, "core=%s · ws=%s · vault=%s · active=%s · %s",
                    deb.coreReady ? "OK" : "OFF",
                    deb.workspaceReady ? "OK" : "OFF",
                    deb.vaultReady ? "OK" : "OFF",
                    deb.activeProcs < 0 ? "?" : String.valueOf(deb.activeProcs),
                    deb.reasonLabel());
            out.add(new ServiceItem(
                    "debian", Group.RUNTIME, displayName("debian", s),
                    deb.stateLabel(), debState, deb.summaryLine(), debDetail,
                    "detail:debian", I18n.t("管理", "Manage")
            ));
        } else if (s.reportedStack == BootstrapPlan.StackMode.EDGENODE) {
            boolean installed = !"not installed".equals(s.debianVersion) && !s.debianVersion.isEmpty();
            out.add(new ServiceItem(
                    "debian", Group.RUNTIME, displayName("debian", s),
                    installed ? I18n.t("按需隔离就绪", "On-Demand Ready") : I18n.t("未安装", "Not Installed"),
                    installed ? State.IDLE : State.STOPPED,
                    installed
                            ? I18n.t("按需私有挂载命名空间，执行后由内核自动回收",
                                    "On-demand private mount namespace, reclaimed on exit")
                            : I18n.t("尚未部署通用栈 Debian 根文件系统", "Universal Debian rootfs not installed"),
                    installed
                            ? String.format(Locale.US, "mode=private-ns · sshd=%s · host_mounts=0",
                                    s.sshdRunning ? "ON" : "OFF")
                            : I18n.t("请在一键部署向导中启用 Debian", "Enable Debian in Deploy Wizard"),
                    "detail:debian", I18n.t("管理", "Manage")
            ));
        } else if (s.reportedStack == BootstrapPlan.StackMode.SHIZUKU_SHELL) {
            out.add(new ServiceItem(
                    "debian", Group.RUNTIME, displayName("debian", s),
                    I18n.t("免 Root 不含", "Termux Only"),
                    State.IDLE,
                    I18n.t("Shizuku 免 Root 模式不含原生 Debian chroot", "No native Debian chroot in Shizuku mode"),
                    I18n.t("请在 Termux 中使用 proot-distro", "Use proot-distro inside Termux"),
                    "app:com.termux", I18n.t("终端", "Term")
            ));
        } else {
            boolean debOn = s.debianMounted;
            out.add(new ServiceItem(
                    "debian", Group.RUNTIME, displayName("debian", s),
                    debOn ? I18n.t("已挂载(未核验)", "Mounted (Unverified)") : I18n.t("未核验", "Unverified"),
                    debOn ? State.RUNNING : State.IDLE,
                    debOn ? I18n.t("旧控制器模式：共享挂载状态未核验", "Legacy controller: shared mounts unverified")
                            : I18n.t("按需挂载 /data/adb/debian/rootfs", "On-demand rootfs mount"),
                    String.format(Locale.US, "/proc=%s · /dev/shm=%s · shared=unverified",
                            debOn ? "ON" : "IDLE", s.debianShmMounted ? "ON" : "IDLE"),
                    "app:com.termux", I18n.t("终端", "Term")
            ));
        }

        boolean shizukuStack = s.reportedStack == BootstrapPlan.StackMode.SHIZUKU_SHELL;
        ServiceSupervision sshSup = supervisionFor(s, "sshd");
        if (shizukuStack) {
            out.add(new ServiceItem(
                    "sshd", Group.RUNTIME, displayName("sshd", s),
                    s.sshdRunning ? I18n.t("运行中", "Running") : I18n.t("Termux 手动", "Manual"),
                    s.sshdRunning ? State.RUNNING : State.IDLE,
                    I18n.t("免 Root 模式由 Termux 独立管理", "Managed manually in Termux (non-Root)"),
                    I18n.t("请在 Termux 中运行 sshd（端口 8022）", "Launch sshd in Termux (port 8022)"),
                    "app:com.termux", I18n.t("终端", "Term")
            ));
        } else {
            out.add(buildSupervisedOrDefault(
                    "sshd", Group.RUNTIME, displayName("sshd", s), sshSup,
                    s.sshdRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                    s.sshdRunning ? State.RUNNING : State.STOPPED,
                    I18n.t("端口 8022 · 公钥认证", "Port 8022 · Pubkey Auth"),
                    s.sshdRunning
                            ? I18n.t("监听 0.0.0.0:8022，支持 USB 转发与 Tailscale 接入",
                                    "Listening on 0.0.0.0:8022 (USB forward & Tailscale)")
                            : I18n.t("守护未运行，授权 Root 后可一键启动", "Daemon offline; start via Root"),
                    s.sshdRunning ? "copy:ssh -p 8022 127.0.0.1" : "svc:sshd-start",
                    s.sshdRunning ? I18n.t("复制", "Copy") : I18n.t("启动", "Start"),
                    "watch:recover:ssh", "svc:sshd-start"
            ));
        }

        boolean vdisp = s.virtualDisplayActive;
        boolean deskLease = s.activeLeases.contains("desktop");
        boolean deskOn = s.isDesktopActive();
        String deskSummary;
        if (vdisp && deskLease) {
            deskSummary = I18n.t("虚拟屏活跃 · 已持有工作站租约", "Virtual display active · lease held");
        } else if (vdisp) {
            deskSummary = I18n.t("虚拟屏活跃 · 未持桌面租约", "Virtual display active · no desktop lease");
        } else if (deskLease) {
            deskSummary = I18n.t("已持有桌面租约 · 未检测到虚拟屏", "Desktop lease held · no virtual display");
        } else {
            deskSummary = I18n.t("等待 PC 发起 2K / 1080p 桌面", "Awaiting PC 2K / 1080p session");
        }
        out.add(new ServiceItem(
                "scrcpy", Group.RUNTIME, displayName("scrcpy", s),
                deskOn ? I18n.t("串流中", "Active") : I18n.t("待机", "Idle"),
                deskOn ? State.ACTIVE : State.IDLE,
                deskSummary,
                String.format(Locale.US, "vdisplay=%s · lease=%s · H.265 / UHID",
                        vdisp ? "ON" : "OFF",
                        deskLease ? "HELD" : "FREE"),
                "copy:op12-ctl desktop", I18n.t("命令", "Cmd")
        ));
    }

    private static void addPipelines(List<ServiceItem> out, TelemetrySnapshot s) {
        ServiceSupervision syncSup = supervisionFor(s, "syncthing");
        String stIdHint = s.syncthingId.isEmpty()
                ? I18n.t("节点 ID 未就绪", "Node ID pending")
                : I18n.t("节点 ID 已就绪（进详情确认复制）", "Node ID ready (copy in detail)");
        out.add(buildSupervisedOrDefault(
                "syncthing", Group.PIPELINE, displayName("syncthing", s), syncSup,
                s.syncthingRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                s.syncthingRunning ? State.RUNNING : State.STOPPED,
                I18n.t("Web :8384 · 同步 :22000", "Web :8384 · Sync :22000"),
                s.metrics.v2 ? (s.syncthingRunning ? I18n.t("本机健康检查通过", "Local health check passed")
                        : I18n.t("检查服务与本机接口", "Check process and local API"))
                        : stIdHint,
                s.syncthingRunning ? "url:http://127.0.0.1:8384" : "svc:syncthing-start",
                s.syncthingRunning ? "Web" : I18n.t("启动", "Start"),
                "watch:recover:sync", "svc:syncthing-start"
        ));

        out.add(new ServiceItem(
                "obsidian", Group.PIPELINE, displayName("obsidian", s),
                s.metrics.vaultReady ? s.obsidianFiles + I18n.t(" 篇", " notes") : I18n.t("未就绪", "Unavailable"),
                !s.metrics.vaultReady ? State.STOPPED : (s.metrics.conflicts > 0 ? State.ALERT : State.RUNNING),
                "/sdcard/Workstation/obsidian_mirror",
                s.metrics.conflicts >= 0
                        ? I18n.t("同步冲突文件 ", "Conflict files ") + s.metrics.conflicts
                        : I18n.t("与 Debian /mnt/obsidian 共享视图", "Shared with Debian /mnt/obsidian"),
                "app:md.obsidian", I18n.t("打开", "Open")
        ));

        String tsIp = ServiceActionPolicy.meshIp(s);
        boolean hasTsIp = !tsIp.isEmpty();
        String fsSummary;
        String fsDetail;
        String fsActionKey;
        String fsActionLabel;
        if (s.fileshareRunning) {
            fsSummary = hasTsIp
                    ? I18n.t("Tailscale 组网 :8088（已就绪）", "Tailscale Mesh :8088 (ready)")
                    : I18n.t("Tailscale 地址缺失 · 请停止", "Tailscale IP missing · stop gateway");
            fsDetail = hasTsIp
                    ? I18n.t("仅在 Tailscale 组网内提供 /sdcard/Workstation/shared（进详情复制地址）",
                            "Serving /sdcard/Workstation/shared over Tailscale (copy URL in detail)")
                    : I18n.t("检测到残留进程但未获取有效 Tailscale IPv4，不可通过内网访问", "Gateway active without valid Tailscale IPv4; unreachable over mesh");
            fsActionKey = "svc:fileshare-stop";
            fsActionLabel = I18n.t("停止", "Stop");
        } else {
            fsSummary = hasTsIp
                    ? I18n.t("Tailscale 组网 :8088（待机）", "Tailscale Mesh :8088 (standby)")
                    : I18n.t("等待 Tailscale 分配地址", "Waiting for Tailscale IP");
            fsDetail = hasTsIp
                    ? I18n.t("默认关闭零占用，按需一键启停", "Off by default for zero footprint")
                    : I18n.t("未获取有效 Tailscale IPv4，暂不可开启网关", "No valid Tailscale IPv4; start blocked");
            fsActionKey = hasTsIp ? "svc:fileshare-start" : "";
            fsActionLabel = hasTsIp ? I18n.t("开启", "Start") : "";
        }
        out.add(new ServiceItem(
                "fileshare", Group.PIPELINE, displayName("fileshare", s),
                s.fileshareRunning ? I18n.t("服务中", "Serving") : I18n.t("待机", "Standby"),
                s.fileshareRunning ? State.ACTIVE : State.IDLE,
                fsSummary,
                fsDetail,
                fsActionKey,
                fsActionLabel
        ));

        boolean tcLease = s.activeLeases.stream().anyMatch(l -> l.equals("transcode") || l.startsWith("transcode-"));
        TranscodeSummary tc = s.metrics.transcode;
        if (tc != null && tc.capable) {
            State tcState;
            String tcLabel;
            String tcSummary;
            if (tc.running > 0) {
                tcState = State.ACTIVE;
                tcLabel = tc.activePct >= 0
                        ? I18n.t("转码 " + tc.activePct + "%", "Enc " + tc.activePct + "%")
                        : I18n.t("转码中", "Encoding");
                String etaPart = tc.activeEtaSec > 0 ? (" · ETA " + tc.activeEtaSec + "s") : "";
                tcSummary = String.format(Locale.US, I18n.t("进行 %d · 排队 %d · %s%s", "Run %d · Queue %d · %s%s"),
                        tc.running, tc.queued, tc.activeCodec.isEmpty() ? "HEVC" : tc.activeCodec.toUpperCase(Locale.US), etaPart);
            } else if (tc.waiting > 0) {
                tcState = State.ALERT;
                tcLabel = I18n.t("等待条件", "Waiting");
                tcSummary = TranscodeSummary.reasonLabel(tc.activeReason);
            } else if (tc.interrupted > 0 || tc.failed > 0) {
                tcState = State.ALERT;
                tcLabel = I18n.t("需处理", "Attention");
                tcSummary = String.format(Locale.US, I18n.t("中断 %d · 失败 %d · 已完成 %d", "Intr %d · Fail %d · Done %d"),
                        tc.interrupted, tc.failed, tc.done);
            } else if (tc.queued > 0) {
                tcState = State.ACTIVE;
                tcLabel = I18n.t("排队 " + tc.queued, "Queued " + tc.queued);
                tcSummary = String.format(Locale.US, I18n.t("待转 %d · 已出 %d · 持久化队列", "In %d · Out %d · Persistent queue"),
                        s.mediaInCount, s.mediaOutCount);
            } else {
                boolean activeFallback = s.ffmpegActive || tcLease;
                tcState = activeFallback ? State.ACTIVE : State.IDLE;
                tcLabel = activeFallback ? I18n.t("转码中", "Encoding") : I18n.t("空闲", "Idle");
                tcSummary = String.format(Locale.US, I18n.t("待转 %d · 已出 %d · 队列完成 %d", "In %d · Out %d · Queue done %d"),
                        s.mediaInCount, s.mediaOutCount, tc.done);
            }
            out.add(new ServiceItem(
                    "mediacodec", Group.PIPELINE, displayName("mediacodec", s),
                    tcLabel, tcState, tcSummary,
                    String.format(Locale.US, "worker=%s · run=%d queue=%d wait=%d done=%d fail=%d intr=%d · lease=%s",
                            tc.workerAlive ? "RUN" : "IDLE", tc.running, tc.queued, tc.waiting,
                            tc.done, tc.failed, tc.interrupted, tcLease ? "HELD" : "FREE"),
                    "detail:mediacodec", I18n.t("队列", "Queue")
            ));
        } else {
            boolean tcActive = s.ffmpegActive || tcLease;
            out.add(new ServiceItem(
                    "mediacodec", Group.PIPELINE, displayName("mediacodec", s),
                    tcActive ? I18n.t("转码中", "Encoding") : I18n.t("空闲", "Idle"),
                    tcActive ? State.ACTIVE : State.IDLE,
                    String.format(Locale.US, I18n.t("待转 %d · 已出 %d · HEVC/H.264", "In %d · Out %d · HEVC/H.264"),
                            s.mediaInCount, s.mediaOutCount),
                    String.format(Locale.US, "ffmpeg=%s · lease=%s · /sdcard/Workstation/media",
                            s.ffmpegActive ? "RUN" : "IDLE",
                            tcLease ? "HELD" : "FREE"),
                    "detail:mediacodec", I18n.t("队列", "Queue")
            ));
        }
    }

    private static void addGovernance(List<ServiceItem> out, TelemetrySnapshot s) {
        String leaseDesc = s.activeLeases.isEmpty()
                ? I18n.t("无活跃租约", "No active leases")
                : (I18n.t("租约: ", "Leases: ") + String.join(", ", s.activeLeases));
        if (s.reportedStack == BootstrapPlan.StackMode.SHIZUKU_SHELL) {
            out.add(new ServiceItem(
                    "op12_auto", Group.GOVERNANCE, displayName("op12_auto", s),
                    I18n.t("需 Root", "Root Only"),
                    State.IDLE,
                    I18n.t("免 Root 模式由系统温控与软降载守护协同", "Non-Root mode relies on soft thermal guard"),
                    String.format(Locale.US, "profile=%s · non-root", s.perfMode),
                    "", ""
            ));
        } else {
            ServiceSupervision autoSup = supervisionFor(s, "op12_auto");
            out.add(buildSupervisedOrDefault(
                    "op12_auto", Group.GOVERNANCE, displayName("op12_auto", s), autoSup,
                    s.autoRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                    s.autoRunning ? State.RUNNING : State.STOPPED,
                    "30s · " + leaseDesc,
                    String.format(Locale.US, "profile=%s · lock=%s · uclamp=%s · walt=%s",
                            s.perfMode, s.perfLock.isEmpty() ? "auto" : s.perfLock, s.uclampMin, s.waltBoost),
                    s.autoRunning ? "" : "svc:auto-start",
                    s.autoRunning ? "" : I18n.t("启动", "Start"),
                    "watch:recover:auto", "svc:auto-start"
            ));
        }

        State guardState = !s.guardRunning ? State.STOPPED : (s.thermalThrottled ? State.ALERT : State.RUNNING);
        String guardLabel = !s.guardRunning
                ? I18n.t("离线", "Stopped")
                : (s.thermalThrottled ? I18n.t("限频中", "Throttled") : I18n.t("守护中", "Protected"));
        out.add(new ServiceItem(
                "guard", Group.GOVERNANCE, displayName("guard", s),
                guardLabel, guardState,
                String.format(Locale.US, I18n.t("壳温 %.1f°C · 80%% 限充 / 43.5°C 线",
                        "Shell %.1f°C · 80%% limit / 43.5°C Cap"), s.shellTempC),
                String.format(Locale.US, "batt=%.1f°C · soc=%d%% (%s)",
                        s.battTempC, s.batteryCap, s.batteryStatus),
                "", ""
        ));

        out.add(new ServiceItem(
                "ai_inference", Group.GOVERNANCE, displayName("ai_inference", s),
                I18n.t("待部署", "Standby"),
                State.DEFERRED,
                I18n.t("计划端口 8080 · 尚未启用", "Planned port 8080 · inactive"),
                I18n.t("按计划暂缓，待模型就位后部署 llama.cpp / whisper.cpp",
                        "Deferred by plan; llama.cpp / whisper.cpp ready to deploy"),
                "", ""
        ));
    }

    private static ServiceSupervision supervisionFor(TelemetrySnapshot s, String uiId) {
        if (s == null || s.metrics == null || s.metrics.watchdog == null) return null;
        WatchdogStatus w = s.metrics.watchdog;
        return (w.capable && w.fresh) ? w.forUiServiceId(uiId) : null;
    }

    private static ServiceItem buildSupervisedOrDefault(
            String id, Group group, String name, ServiceSupervision sup,
            String baseStatus, State baseState, String baseSummary, String baseDetail,
            String baseActionKey, String baseActionLabel,
            String recoverActionKey, String startActionKey
    ) {
        if (sup == null) {
            return new ServiceItem(id, group, name, baseStatus, baseState, baseSummary, baseDetail, baseActionKey, baseActionLabel);
        }
        String supLine = String.format(Locale.US, "%s · actual=%s · last=%s(%s)",
                sup.desiredLabel(), sup.actual, sup.lastAction, sup.lastResult);
        String mergedDetail = baseDetail + "\n" + supLine + " · " + sup.reasonLabel();
        if ("HEALTHY".equals(sup.state)) {
            return new ServiceItem(id, group, name, baseStatus, baseState, baseSummary, mergedDetail, baseActionKey, baseActionLabel);
        }
        State mappedState = switch (sup.state) {
            case "MANUAL_STOP", "MAINTENANCE", "WAIT_UNLOCK", "OBSERVE" -> State.IDLE;
            case "CHECKING", "COOLDOWN", "PAUSED", "DEGRADED" -> State.ALERT;
            default -> baseState;
        };
        String mappedSummary = sup.desiredLabel() + " · " + sup.reasonLabel();
        String actKey = baseActionKey;
        String actLabel = baseActionLabel;
        if ("MANUAL_STOP".equals(sup.state) || "MAINTENANCE".equals(sup.state)) {
            actKey = startActionKey;
            actLabel = I18n.t("启动", "Start");
        } else if ("PAUSED".equals(sup.state) || "COOLDOWN".equals(sup.state) || "DEGRADED".equals(sup.state)) {
            actKey = recoverActionKey;
            actLabel = I18n.t("恢复", "Recover");
        }
        return new ServiceItem(id, group, name, sup.stateLabel(), mappedState, mappedSummary, mergedDetail, actKey, actLabel);
    }
}
