package com.op12.workstation.domain;

import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.Collections;

public final class ServiceGuideCatalog {
    private ServiceGuideCatalog() {}

    public static ServiceGuide forService(String serviceId, TelemetrySnapshot s) {
        String tsIp = (s != null && !s.tailscaleIp.isEmpty()) ? s.tailscaleIp : "100.64.0.1";
        String stId = (s != null && !s.syncthingId.isEmpty()) ? s.syncthingId : "";
        boolean debMounted = s != null && s.debianMounted;
        boolean sshdOn = s != null && s.sshdRunning;
        boolean stOn = s != null && s.syncthingRunning;
        boolean fsOn = s != null && s.fileshareRunning;
        boolean autoOn = s != null && s.autoRunning;
        String title = ServiceCatalogMapper.displayName(serviceId, s);

        return switch (serviceId) {
            case "debian" -> buildDebian(title, debMounted);
            case "sshd" -> buildSshd(title, sshdOn, tsIp);
            case "scrcpy" -> buildScrcpy(title);
            case "syncthing" -> buildSyncthing(title, stOn, stId);
            case "obsidian" -> buildObsidian(title);
            case "fileshare" -> buildFileshare(title, fsOn, tsIp);
            case "mediacodec" -> buildMediaCodec(title);
            case "op12_auto" -> buildAuto(title, autoOn);
            case "guard" -> buildGuard(title);
            case "ai_inference" -> buildAi(title);
            default -> new ServiceGuide(
                    serviceId, title,
                    I18n.t("已移植的边缘工作站模块。", "Ported edge workstation module."),
                    I18n.t("请在节点列表查看实时状态。", "Monitor live runtime status in Services."),
                    Arrays.asList(I18n.t("返回服务列表选择对应模块。", "Return to Services and pick a module.")),
                    Collections.emptyList(), Collections.emptyList(), false
            );
        };
    }

    private static ServiceGuide buildDebian(String title, boolean mounted) {
        return new ServiceGuide(
                "debian", title,
                I18n.t("将骁龙 8 Gen 3 与 16GB 内存映射为原生 ARM64 Debian 13.3 运行时（内置 Python 3.13 与 apt），与 Android 宿主完全隔离。",
                        "Native ARM64 Debian 13.3 chroot runtime powered by Snapdragon 8 Gen 3 & 16GB RAM (Python 3.13 + apt), isolated from Android."),
                I18n.t("适合在手机本地运行 Python 脚本、批处理 /mnt/obsidian 笔记、轻量编译或自动化任务，亦可由 PC 通过 USB 一键接入。",
                        "Run Python automation, batch-process /mnt/obsidian notes, compile code, or attach from Windows over USB."),
                Arrays.asList(
                        I18n.t("零门槛实验：直接点击下方「快捷实验台」预设按钮，无需输入命令即可巡检环境与目录。",
                                "Instant Lab: tap any preset below to inspect hardware, Obsidian vault, Python, or network sockets."),
                        I18n.t("交互终端：点「复制进壳命令」再点「打开 Termux」粘贴运行（exit 安全退出）。",
                                "Interactive Shell: copy enter command, launch Termux, paste and run (type exit to leave cleanly)."),
                        I18n.t("PC 联动：插上 USB 在 Windows 执行 op12-ctl debian 即可大屏操作。",
                                "Desktop Link: run op12-ctl debian on Windows over USB for full keyboard workflows.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("打开 Termux", "Open Termux"), ActionType.OPEN_APP, "com.termux", true),
                        new EntryAction(I18n.t("复制进壳命令", "Copy Enter Cmd"), ActionType.COPY_TEXT, "su -c '/data/adb/ap/bin/op12_debian enter'", false),
                        new EntryAction(mounted ? I18n.t("校验挂载", "Verify Mount") : I18n.t("挂载环境", "Mount Rootfs"), ActionType.ROOT_ACTION, "deb:mount", false),
                        new EntryAction(I18n.t("安全卸载", "Safe Unmount"), ActionType.ROOT_ACTION, "deb:umount", false)
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("系统与存储", "Sys & Disk"), ActionType.ROOT_ACTION, "deb:sysinfo", false),
                        new EntryAction(I18n.t("浏览笔记库", "List Vault"), ActionType.ROOT_ACTION, "deb:ls-obsidian", false),
                        new EntryAction(I18n.t("Python 自检", "Python 3.13"), ActionType.ROOT_ACTION, "deb:py-test", false),
                        new EntryAction(I18n.t("工作目录", "Workspace"), ActionType.ROOT_ACTION, "deb:ls-ws", false),
                        new EntryAction(I18n.t("网络与端口", "Net & Ports"), ActionType.ROOT_ACTION, "deb:net", false),
                        new EntryAction(I18n.t("刷新 apt 源", "apt update"), ActionType.ROOT_ACTION, "deb:apt-update", false)
                ),
                true
        );
    }

    private static ServiceGuide buildSshd(String title, boolean running, String tsIp) {
        return new ServiceGuide(
                "sshd", title,
                I18n.t("常驻手机端的加密 SSH/SFTP 守护进程（端口 8022，仅公钥认证），支持 PC 终端与 IDE 远程接入。",
                        "Persistent OpenSSH/SFTP daemon on port 8022 (pubkey-only) for remote terminal and VS Code workflows."),
                I18n.t("适合 PC 远程运维手机、SFTP 传文件或搭配 tmux 运行断线不中断的后台任务。",
                        "Remote administration from Windows, SFTP file transfers, and persistent tmux background sessions."),
                Arrays.asList(
                        I18n.t("USB 直连：保持纯充电模式，PC 运行 op12-ctl ssh 即可免密登录。",
                                "USB Link: keep No Data Transfer mode and run op12-ctl ssh on PC."),
                        I18n.t("无线直连：Tailscale 组网内执行 ssh -p 8022 " + tsIp + "。",
                                "Wireless Link: connect over Tailscale via ssh -p 8022 " + tsIp + "."),
                        I18n.t("会话保持：搭配 tmux new-session -A -s workstation 锁屏不断线。",
                                "Persistent Session: use tmux new-session -A -s workstation.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("打开 Termux", "Open Termux"), ActionType.OPEN_APP, "com.termux", true),
                        new EntryAction(I18n.t("复制 USB 命令", "Copy USB Cmd"), ActionType.COPY_TEXT, "op12-ctl ssh", false),
                        new EntryAction(I18n.t("复制无线地址", "Copy Mesh Cmd"), ActionType.COPY_TEXT, "ssh -p 8022 " + tsIp, false),
                        new EntryAction(running ? I18n.t("重启 SSHD", "Restart SSHD") : I18n.t("启动 SSHD", "Start SSHD"),
                                ActionType.ROOT_ACTION, running ? "svc:sshd-restart" : "svc:sshd-start", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildScrcpy(String title) {
        return new ServiceGuide(
                "scrcpy", title,
                I18n.t("在后台创建独立 2K/1080p 虚拟屏并以 H.265 串流至 Windows，支持 UHID 键鼠，手机本屏独立不受干扰。",
                        "Spawns an off-screen 2K/1080p virtual display streamed over H.265 with UHID keyboard/mouse input."),
                I18n.t("适合在电脑大屏使用手机应用与多窗口办公；启动自动切入性能站档，关闭自动恢复均衡。",
                        "Desktop-class multitasking for mobile apps; automatically acquires workstation profile lease."),
                Arrays.asList(
                        I18n.t("PC 启动：运行 op12-ctl desktop 或在 http://127.0.0.1:18080 一键拉起。",
                                "Launch from PC: run op12-ctl desktop or open http://127.0.0.1:18080."),
                        I18n.t("租约互斥：自动持有 desktop 租约，与视频转码并发不冲突。",
                                "Lease Guard: holds desktop lease to prevent profile conflicts with transcoding.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("复制桌面命令", "Copy Desktop Cmd"), ActionType.COPY_TEXT, "op12-ctl desktop", true),
                        new EntryAction(I18n.t("复制控制台地址", "Copy Deck URL"), ActionType.COPY_TEXT, "http://127.0.0.1:18080", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildSyncthing(String title, boolean running, String stId) {
        return new ServiceGuide(
                "syncthing", title,
                I18n.t("端到端加密去中心化同步引擎（v2.2.0），在手机、PC 与 NAS 间点对点同步，无第三方云中转。",
                        "End-to-end encrypted P2P mesh file synchronization across phone, desktop, and NAS with zero cloud middleman."),
                I18n.t("将 1TB UFS 4.0 作为随身节点；PC 推送 Obsidian 时自动原子暂停/恢复，避免冲突副本。",
                        "Turns 1TB UFS 4.0 storage into a portable sync node with atomic pause/resume during Obsidian pushes."),
                Arrays.asList(
                        I18n.t("本机管理：点「打开 Web 控制台」直接查看同步目录与速率。",
                                "Local Console: tap Open Web UI to inspect folders and peer links."),
                        I18n.t("节点配对：复制本机节点 ID 并粘贴到对端设备即可加密互联。",
                                "Pair Peer: copy Node ID and add it on your PC or NAS Syncthing instance.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("打开 Web 控制台", "Open Web UI"), ActionType.OPEN_URL, "http://127.0.0.1:8384", true),
                        new EntryAction(I18n.t("查看同步日志", "Sync Log"), ActionType.ROOT_ACTION, "log:syncthing", false),
                        new EntryAction(I18n.t("复制节点 ID", "Copy Node ID"), ActionType.COPY_TEXT, stId.isEmpty() ? "(none)" : stId, false),
                        new EntryAction(running ? I18n.t("重启同步服务", "Restart Sync") : I18n.t("启动同步服务", "Start Sync"),
                                ActionType.ROOT_ACTION, running ? "svc:syncthing-restart" : "svc:syncthing-start", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildObsidian(String title) {
        return new ServiceGuide(
                "obsidian", title,
                I18n.t("Windows 知识库的本地全量镜像（/sdcard/Workstation/obsidian_mirror），同步挂载至 Debian /mnt/obsidian。",
                        "Full local mirror of your Obsidian vault at /sdcard/Workstation/obsidian_mirror, bound to Debian /mnt/obsidian."),
                I18n.t("随时随地查阅与编辑笔记，并可直接在 Debian 中运行 Python 脚本对知识库执行统计、检索与编译。",
                        "Browse and edit on mobile or run Python indexing/lint pipelines directly inside Debian."),
                Arrays.asList(
                        I18n.t("PC 推送至手机：Windows 运行 op12-ctl sync-push（自动协调 Syncthing）。",
                                "Push from PC: run op12-ctl sync-push on Windows."),
                        I18n.t("手机拉回 PC：编辑后运行 op12-ctl sync-pull 回写主库。",
                                "Pull to PC: run op12-ctl sync-pull after mobile edits."),
                        I18n.t("快速巡检：直接打开 Obsidian 或点击「近期笔记」核验最新修改。",
                                "Quick Inspect: launch Obsidian or list recently modified notes below.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("打开 Obsidian", "Open Obsidian"), ActionType.OPEN_APP, "md.obsidian", true),
                        new EntryAction(I18n.t("查看近期笔记", "Recent Notes"), ActionType.ROOT_ACTION, "obs:recent-notes", false),
                        new EntryAction(I18n.t("复制推送命令", "Copy Push Cmd"), ActionType.COPY_TEXT, "op12-ctl sync-push", false),
                        new EntryAction(I18n.t("复制拉回命令", "Copy Pull Cmd"), ActionType.COPY_TEXT, "op12-ctl sync-pull", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildFileshare(String title, boolean running, String tsIp) {
        String url = "http://" + tsIp + ":8088";
        return new ServiceGuide(
                "fileshare", title,
                I18n.t("按需启停的私有 HTTP 文件网关，严格绑定至 Tailscale 加密虚拟网卡 " + tsIp + ":8088，不向公网与普通 Wi-Fi 暴露。",
                        "On-demand HTTP file gateway strictly bound to Tailscale interface " + tsIp + ":8088."),
                I18n.t("免插线跨设备高速下载 /sdcard/Workstation/shared 中的共享与转码文件，用完即停零常驻功耗。",
                        "Wirelessly pull files from /sdcard/Workstation/shared on any Tailscale peer, then shut down cleanly."),
                Arrays.asList(
                        I18n.t("放入共享目录：将需分享的文件放到 /sdcard/Workstation/shared 后点击开启。",
                                "Stage Files: place files in /sdcard/Workstation/shared and start the gateway."),
                        I18n.t("跨端访问：在组网内设备打开 " + url + " 浏览下载，结束后点击停止。",
                                "Browse & Stop: open " + url + " on peers, then stop to free resources.")
                ),
                Arrays.asList(
                        new EntryAction(running ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"),
                                ActionType.ROOT_ACTION, running ? "svc:fileshare-stop" : "svc:fileshare-start", true),
                        new EntryAction(I18n.t("查看共享目录", "List Shared"), ActionType.ROOT_ACTION, "fileshare:list", false),
                        new EntryAction(I18n.t("浏览器打开", "Open in Browser"), ActionType.OPEN_URL, url, false),
                        new EntryAction(I18n.t("复制网关地址", "Copy URL"), ActionType.COPY_TEXT, url, false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildMediaCodec(String title) {
        return new ServiceGuide(
                "mediacodec", title,
                I18n.t("调用骁龙 8 Gen 3 专用硬件视频编码单元（HEVC / H.264 / AV1），实测 1080p HEVC 可达 4.6x 实时速度。",
                        "Snapdragon 8 Gen 3 hardware video encoding pipeline (HEVC / H.264 / AV1) achieving ~4.6x realtime at 1080p."),
                I18n.t("离线代工压制大体积视频，释放电脑 GPU；执行期间自动持有 transcode 性能租约。",
                        "Offload heavy video compression from your PC while automatically managing the transcode profile lease."),
                Arrays.asList(
                        I18n.t("本机批量转码：将视频放入 /sdcard/Workstation/media/in 后点「批量 HEVC 硬编」。",
                                "Local Batch: place videos in /sdcard/Workstation/media/in and trigger HEVC batch."),
                        I18n.t("PC 一键代工：在 PC 控制台 http://127.0.0.1:18080 提交视频，自动上传、硬编并回传。",
                                "PC Offload: submit files via http://127.0.0.1:18080 for automated round-trip encoding.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("检查媒体队列", "Inspect Queue"), ActionType.ROOT_ACTION, "media:list", true),
                        new EntryAction(I18n.t("批量 HEVC 1080p", "Batch HEVC 1080p"), ActionType.ROOT_ACTION, "media:batch-hevc", false),
                        new EntryAction(I18n.t("复制控制台地址", "Copy Deck URL"), ActionType.COPY_TEXT, "http://127.0.0.1:18080", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildAuto(String title, boolean running) {
        return new ServiceGuide(
                "op12_auto", title,
                I18n.t("每 30 秒巡检活跃租约、虚拟显示、转码进程与电量，自动在均衡 / 性能站 / 节能三档之间无感切换。",
                        "30-second telemetry loop coordinating Balanced / Workstation / Powersave profiles based on active leases and battery."),
                I18n.t("省去手动调频：启动投屏或转码自动满血，空闲自动回落，低电量优先保续航；支持手动锁定。",
                        "Zero-touch performance scaling with manual lock override available in the Control tab."),
                Arrays.asList(
                        I18n.t("自动托管：保持常驻即可自动响应工作负载变化。",
                                "Autopilot: keep running for hands-free workload scaling."),
                        I18n.t("日志审计：点击「查看调度日志」追踪最近切换决策。",
                                "Audit Log: inspect recent profile transitions below.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("查看调度日志", "Scheduler Log"), ActionType.ROOT_ACTION, "log:auto", true),
                        new EntryAction(running ? I18n.t("停止调度器", "Stop Engine") : I18n.t("启动调度器", "Start Engine"),
                                ActionType.ROOT_ACTION, running ? "svc:auto-stop" : "svc:auto-start", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildGuard(String title) {
        return new ServiceGuide(
                "guard", title,
                I18n.t("长时插电运行核心保护阀：电量达 80% 启用旁路供电，壳温 43.5°C 或电池 42°C 时触发软限频信号。",
                        "Thermal & battery safety daemon: enables 80% bypass power and signals soft CPU cap at 43.5C shell / 42C battery."),
                I18n.t("与 op12_perf 协同让路：高温时 X4 超大核暂降至 2.69GHz，降温自动回弹 3.30GHz。",
                        "Coordinates with op12_perf to throttle Prime X4 core under load and recover automatically when cool."),
                Arrays.asList(
                        I18n.t("开机常驻：遥测页曲线上的红虚线即 43.5°C 软限频警戒线。",
                                "Always-On: dashed red line on the Telemetry chart marks the 43.5C threshold."),
                        I18n.t("记录核验：点击「查看温控日志」核对旁路与限频触发历史。",
                                "Verify History: inspect bypass and thermal guard events below.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("查看温控日志", "Thermal Log"), ActionType.ROOT_ACTION, "log:guard", true)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildAi(String title) {
        return new ServiceGuide(
                "ai_inference", title,
                I18n.t("预留的离线端侧推理节点（llama.cpp / whisper.cpp），面向 Adreno Vulkan 与 16GB 内存设计。",
                        "Reserved offline local LLM & ASR inference node (llama.cpp / whisper.cpp) targeting Adreno Vulkan."),
                I18n.t("当前按约定暂缓部署；端口 8080、clang 21 与 ~/workstation/models 目录已预留就绪。",
                        "Deferred by plan; port 8080, clang 21, and models directory are reserved conflict-free."),
                Arrays.asList(
                        I18n.t("当前状态：零资源占用，端口 8080 独立保留。",
                                "Status: zero footprint with port 8080 cleanly reserved."),
                        I18n.t("后续接入：模型文件就位后可直接拉起并在此页监控推理吞吐。",
                                "Future Deployment: drop GGUF models to activate local API monitoring here.")
                ),
                Collections.emptyList(), Collections.emptyList(), false
        );
    }
}
