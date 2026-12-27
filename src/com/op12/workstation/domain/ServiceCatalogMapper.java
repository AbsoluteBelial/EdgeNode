package com.op12.workstation.domain;

import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.ServiceItem.Group;
import com.op12.workstation.model.ServiceItem.State;
import com.op12.workstation.model.TelemetrySnapshot;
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
            case "guard" -> I18n.t("温控与旁路守护 v1.4", "Thermal & Charge Guard");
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
        return Collections.unmodifiableList(out);
    }

    public static int countOnline(TelemetrySnapshot s) {
        if (s == null) return 0;
        int n = 1; // obsidian vault mirror always mounted on local storage
        if (s.debianMounted) n++;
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
        boolean debOn = s.debianMounted;
        out.add(new ServiceItem(
                "debian", Group.RUNTIME, displayName("debian", s),
                debOn ? I18n.t("已挂载", "Mounted") : I18n.t("就绪", "Ready"),
                debOn ? State.RUNNING : State.IDLE,
                debOn ? I18n.t("chroot ARM64 环境在线", "ARM64 chroot online")
                        : I18n.t("按需挂载 /data/adb/debian/rootfs", "On-demand rootfs mount"),
                String.format(Locale.US, "/proc=%s · /dev/shm(2G)=%s · /mnt/obsidian=bind",
                        debOn ? "ON" : "IDLE", s.debianShmMounted ? "ON" : "IDLE"),
                "app:com.termux", I18n.t("终端", "Term")
        ));

        out.add(new ServiceItem(
                "sshd", Group.RUNTIME, displayName("sshd", s),
                s.sshdRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                s.sshdRunning ? State.RUNNING : State.STOPPED,
                I18n.t("端口 8022 · 公钥认证", "Port 8022 · Pubkey Auth"),
                s.sshdRunning
                        ? I18n.t("监听 0.0.0.0:8022，支持 USB 转发与 Tailscale 接入",
                                "Listening on 0.0.0.0:8022 (USB forward & Tailscale)")
                        : I18n.t("守护未运行，授权 Root 后可一键启动", "Daemon offline; start via Root"),
                s.sshdRunning ? "copy:op12-ctl ssh" : "svc:sshd-start",
                s.sshdRunning ? I18n.t("复制", "Copy") : I18n.t("启动", "Start")
        ));

        boolean deskOn = s.isDesktopActive();
        out.add(new ServiceItem(
                "scrcpy", Group.RUNTIME, displayName("scrcpy", s),
                deskOn ? I18n.t("串流中", "Active") : I18n.t("待机", "Idle"),
                deskOn ? State.ACTIVE : State.IDLE,
                deskOn ? I18n.t("虚拟屏活跃 · 已持有工作站租约", "Virtual display active · lease held")
                        : I18n.t("等待 PC 发起 2K / 1080p 桌面", "Awaiting PC 2K / 1080p session"),
                String.format(Locale.US, "vdisplay=%s · lease=%s · H.265 / UHID",
                        s.virtualDisplayActive ? "ON" : "OFF",
                        s.activeLeases.contains("desktop") ? "HELD" : "FREE"),
                "copy:op12-ctl desktop", I18n.t("命令", "Cmd")
        ));
    }

    private static void addPipelines(List<ServiceItem> out, TelemetrySnapshot s) {
        String shortId = s.syncthingId.length() > 19
                ? s.syncthingId.substring(0, 19) + "..."
                : (s.syncthingId.isEmpty() ? "--" : s.syncthingId);
        out.add(new ServiceItem(
                "syncthing", Group.PIPELINE, displayName("syncthing", s),
                s.syncthingRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                s.syncthingRunning ? State.RUNNING : State.STOPPED,
                I18n.t("Web :8384 · 同步 :22000", "Web :8384 · Sync :22000"),
                I18n.t("设备 ID: ", "Node ID: ") + shortId,
                s.syncthingRunning ? "url:http://127.0.0.1:8384" : "svc:syncthing-start",
                s.syncthingRunning ? "Web" : I18n.t("启动", "Start")
        ));

        out.add(new ServiceItem(
                "obsidian", Group.PIPELINE, displayName("obsidian", s),
                s.obsidianFiles + I18n.t(" 篇", " files"),
                State.RUNNING,
                "/sdcard/Workstation/obsidian_mirror",
                I18n.t("与 Debian /mnt/obsidian 共享视图，支持 USB 原子推拉",
                        "Shared with Debian /mnt/obsidian; atomic USB push/pull"),
                "app:md.obsidian", I18n.t("打开", "Open")
        ));

        String tsHost = s.tailscaleIp.isEmpty() ? "100.64.0.1" : s.tailscaleIp;
        out.add(new ServiceItem(
                "fileshare", Group.PIPELINE, displayName("fileshare", s),
                s.fileshareRunning ? I18n.t("服务中", "Serving") : I18n.t("待机", "Standby"),
                s.fileshareRunning ? State.ACTIVE : State.IDLE,
                tsHost + ":8088 · Tailscale",
                s.fileshareRunning
                        ? I18n.t("仅在 Tailscale 组网内提供 /sdcard/Workstation/shared", "Serving /sdcard/Workstation/shared over Tailscale")
                        : I18n.t("默认关闭零占用，按需一键启停", "Off by default for zero footprint"),
                s.fileshareRunning ? "svc:fileshare-stop" : "svc:fileshare-start",
                s.fileshareRunning ? I18n.t("停止", "Stop") : I18n.t("开启", "Start")
        ));

        boolean tcActive = s.ffmpegActive || s.activeLeases.contains("transcode");
        out.add(new ServiceItem(
                "mediacodec", Group.PIPELINE, displayName("mediacodec", s),
                tcActive ? I18n.t("转码中", "Encoding") : I18n.t("空闲", "Idle"),
                tcActive ? State.ACTIVE : State.IDLE,
                String.format(Locale.US, I18n.t("待转 %d · 已出 %d · HEVC/AV1", "In %d · Out %d · HEVC/AV1"),
                        s.mediaInCount, s.mediaOutCount),
                String.format(Locale.US, "ffmpeg=%s · lease=%s · /sdcard/Workstation/media",
                        s.ffmpegActive ? "RUN" : "IDLE",
                        s.activeLeases.contains("transcode") ? "HELD" : "FREE"),
                "detail:mediacodec", I18n.t("队列", "Queue")
        ));
    }

    private static void addGovernance(List<ServiceItem> out, TelemetrySnapshot s) {
        String leaseDesc = s.activeLeases.isEmpty()
                ? I18n.t("无活跃租约", "No active leases")
                : (I18n.t("租约: ", "Leases: ") + String.join(", ", s.activeLeases));
        out.add(new ServiceItem(
                "op12_auto", Group.GOVERNANCE, displayName("op12_auto", s),
                s.autoRunning ? I18n.t("运行中", "Running") : I18n.t("离线", "Stopped"),
                s.autoRunning ? State.RUNNING : State.STOPPED,
                "30s · " + leaseDesc,
                String.format(Locale.US, "profile=%s · lock=%s · uclamp=%s · walt=%s",
                        s.perfMode, s.perfLock.isEmpty() ? "auto" : s.perfLock, s.uclampMin, s.waltBoost),
                s.autoRunning ? "" : "svc:auto-start",
                s.autoRunning ? "" : I18n.t("启动", "Start")
        ));

        State guardState = !s.guardRunning ? State.STOPPED : (s.thermalThrottled ? State.ALERT : State.RUNNING);
        String guardLabel = !s.guardRunning
                ? I18n.t("离线", "Stopped")
                : (s.thermalThrottled ? I18n.t("限频中", "Throttled") : I18n.t("守护中", "Protected"));
        out.add(new ServiceItem(
                "guard", Group.GOVERNANCE, displayName("guard", s),
                guardLabel, guardState,
                String.format(Locale.US, I18n.t("壳温 %.1f°C · 80%% 旁路 / 43.5°C 线",
                        "Shell %.1f°C · 80%% Bypass / 43.5°C Cap"), s.shellTempC),
                String.format(Locale.US, "batt=%.1f°C · soc=%d%% (%s)",
                        s.battTempC, s.batteryCap, s.isBypassActive() ? "bypass" : s.batteryStatus),
                "", ""
        ));

        out.add(new ServiceItem(
                "ai_inference", Group.GOVERNANCE, displayName("ai_inference", s),
                I18n.t("待部署", "Standby"),
                State.DEFERRED,
                I18n.t("端口 8080 预留 · Vulkan/Clang 就绪", "Port 8080 reserved · Vulkan ready"),
                I18n.t("按计划暂缓，待模型就位后部署 llama.cpp / whisper.cpp",
                        "Deferred by plan; llama.cpp / whisper.cpp ready to deploy"),
                "", ""
        ));
    }
}
