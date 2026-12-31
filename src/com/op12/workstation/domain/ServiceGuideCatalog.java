package com.op12.workstation.domain;

import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ServiceGuideCatalog {
    private ServiceGuideCatalog() {}

    public static ServiceGuide forService(String serviceId, TelemetrySnapshot s) {
        return forService(serviceId, s, BootstrapPlan.StackMode.NONE);
    }

    public static ServiceGuide forService(String serviceId, TelemetrySnapshot s, BootstrapPlan.StackMode detectedStack) {
        String tsIp = ServiceActionPolicy.meshIp(s);
        String stId = (s != null && !s.syncthingId.isEmpty()) ? s.syncthingId : "";
        boolean sshdOn = s != null && s.sshdRunning;
        boolean stOn = s != null && s.syncthingRunning;
        boolean fsOn = s != null && s.fileshareRunning;
        boolean autoOn = s != null && s.autoRunning;
        BootstrapPlan.StackMode stack = ServiceActionPolicy.displayStack(detectedStack, s);
        String title = ServiceCatalogMapper.displayName(serviceId, s);

        boolean debPrivateNs = s != null && s.metrics != null && s.metrics.debian != null
                && s.metrics.debian.capable && s.metrics.debian.privateNsCapable;
        return switch (serviceId) {
            case "debian" -> buildDebian(title, stack, debPrivateNs);
            case "sshd" -> buildSshd(title, sshdOn, tsIp, stack);
            case "scrcpy" -> buildScrcpy(title);
            case "syncthing" -> buildSyncthing(title, stOn, stId, stack);
            case "obsidian" -> buildObsidian(title);
            case "fileshare" -> buildFileshare(title, fsOn, tsIp);
            case "mediacodec" -> buildMediaCodec(title);
            case "op12_auto" -> buildAuto(title, autoOn, stack);
            case "guard" -> buildGuard(title);
            case "ai_inference" -> buildAi(title);
            default -> new ServiceGuide(
                    serviceId, title,
                    I18n.t("边缘工作站受管模块。", "Managed edge workstation module."),
                    I18n.t("在服务列表中查看实时状态与可用操作。", "Inspect live status and available actions in Services."),
                    Arrays.asList(
                            I18n.t("返回服务列表确认该模块的当前运行状态。", "Return to Services to verify live module status."),
                            I18n.t("如需特权控制，请先确认 Root 或 Shizuku 已授权。", "Confirm Root or Shizuku authorization before running privileged actions.")
                    ),
                    Collections.emptyList(), Collections.emptyList(), false
            );
        };
    }

    private static ServiceGuide buildDebian(String title, BootstrapPlan.StackMode stack, boolean privateNsCapable) {
        boolean universal = stack == BootstrapPlan.StackMode.EDGENODE;
        String enterCmd = universal
                ? "su -c '/data/adb/edgenode/bin/edgenode_debian enter'"
                : "su -c '/data/adb/ap/bin/op12_debian enter'";
        List<String> steps = universal
                ? Arrays.asList(
                        I18n.t("只读体检：先点击「检查环境」确认 rootfs 与私有隔离状态（无需手动挂卸）。",
                                "Read-only check: tap Doctor to verify rootfs and private namespace state (no manual mount needed)."),
                        I18n.t("按需隔离执行：快捷实验台与进壳命令均在独立私有挂载空间运行，退出由内核自动回收。",
                                "On-demand isolation: presets and enter run in per-command private mount namespaces reclaimed on exit.")
                )
                : (privateNsCapable
                        ? Arrays.asList(
                                I18n.t("受控日常任务：W01 笔记检索（/sdcard/Workstation/notes_scope 或 obsidian_mirror 子目录）与 W03 离线计算（/sdcard/Workstation/samples）均以 UID 60100 在独立私有空间运行，无需先挂载宿主。",
                                        "Controlled workflows: W01 Notes (/sdcard/Workstation/notes_scope or obsidian_mirror subdirs) and W03 Compute (/sdcard/Workstation/samples) run as UID 60100 in private namespaces without pre-mounting."),
                                I18n.t("私有空间按需挂卸：点击「挂载环境」拉起独立 7 点私有挂载（宿主 PID 1 零污染）；「卸载环境」属高风险操作，需二次确认且强制核验活跃会话与归属。",
                                        "Private namespace mount: tap Mount All for isolated 7-point mounts (zero host PID 1 drift); Unmount is high-risk, requires confirmation, and verifies active sessions and ownership.")
                        )
                        : Arrays.asList(
                                I18n.t("受控日常任务：W01 笔记检索与 W03 离线计算均在独立私有挂载空间运行，无需从 App 挂载宿主 Debian。",
                                        "Controlled workflows: W01 Notes and W03 Compute run in isolated private mount namespaces without host mounting."),
                                I18n.t("只读巡检优先：点击「检查环境」只读核验 7 点挂载与归属；F05.1 保护期间 App 已阻断手控挂卸。",
                                        "Read-only first: tap Doctor to verify mounts and ownership; manual host mount/unmount remains blocked during F05.1 protection.")
                        ));
        List<EntryAction> entryActions = universal
                ? Arrays.asList(
                        new EntryAction(I18n.t("检查环境", "Doctor"), ActionType.ROOT_ACTION, "deb:doctor", true),
                        new EntryAction(I18n.t("打开 Termux", "Open Termux"), ActionType.OPEN_APP, "com.termux", false),
                        new EntryAction(I18n.t("复制进壳命令", "Copy Enter Cmd"), ActionType.COPY_TEXT, enterCmd, false)
                )
                : Arrays.asList(
                        new EntryAction(I18n.t("检查环境", "Doctor"), ActionType.ROOT_ACTION, "deb:doctor", true),
                        new EntryAction(I18n.t("挂载环境", "Mount All"), ActionType.ROOT_ACTION, "deb:mount", false),
                        new EntryAction(I18n.t("仅挂核心", "Mount Core"), ActionType.ROOT_ACTION, "deb:mount-core", false),
                        new EntryAction(I18n.t("卸载环境", "Unmount"), ActionType.ROOT_ACTION, "deb:umount", false),
                        new EntryAction(I18n.t("运行降权任务自检", "Run Unpriv Self-Test"), ActionType.ROOT_ACTION, "deb:task-selftest", false),
                        new EntryAction(I18n.t("任务队列", "Task Queue"), ActionType.ROOT_ACTION, "deb:task-list", false),
                        new EntryAction(I18n.t("打开 Termux", "Open Termux"), ActionType.OPEN_APP, "com.termux", false),
                        new EntryAction(I18n.t("复制进壳命令", "Copy Enter Cmd"), ActionType.COPY_TEXT, enterCmd, false)
                );
        return new ServiceGuide(
                "debian", title,
                I18n.t("本地原生 ARM64 Debian 13.3 运行时（内置 Python 3.13 与 apt），承载降权隔离工作流（UID 60100、Cap=0）与按需维护容器。",
                        "Native ARM64 Debian 13.3 runtime (Python 3.13 + apt) hosting unprivileged isolated workflows (UID 60100, Cap=0) and on-demand maintenance shell."),
                I18n.t("适用于本地只读笔记检索（W01）、离线 CSV/JSON/SQLite 计算（W03）及只读环境巡检，严禁擅自改写源目录。",
                        "Built for read-only local notes search (W01), offline CSV/JSON/SQLite compute (W03), and read-only runtime checks without modifying source folders."),
                steps,
                entryActions,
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

    private static ServiceGuide buildSshd(String title, boolean running, String tsIp, BootstrapPlan.StackMode stack) {
        boolean hasTsIp = !tsIp.isEmpty();
        boolean shizuku = stack == BootstrapPlan.StackMode.SHIZUKU_SHELL;
        String usbCmd = (stack == BootstrapPlan.StackMode.LEGACY_OP12 || stack == BootstrapPlan.StackMode.NONE)
                ? "op12-ctl ssh" : "ssh -p 8022 127.0.0.1";
        List<EntryAction> actions = new ArrayList<>(7);
        actions.add(new EntryAction(I18n.t("打开 Termux", "Open Termux"), ActionType.OPEN_APP, "com.termux", true));
        actions.add(new EntryAction(I18n.t("复制本地/USB 命令", "Copy Local/USB Cmd"), ActionType.COPY_TEXT, usbCmd, false));
        if (hasTsIp) {
            actions.add(new EntryAction(I18n.t("复制无线地址", "Copy Mesh Cmd"), ActionType.COPY_TEXT, "ssh -p 8022 " + tsIp, false));
        }
        if (!shizuku) {
            actions.add(new EntryAction(running ? I18n.t("重启 SSHD", "Restart SSHD") : I18n.t("启动 SSHD", "Start SSHD"),
                    ActionType.ROOT_ACTION, running ? "svc:sshd-restart" : "svc:sshd-start", false));
            actions.add(new EntryAction(I18n.t("手动停止 (跨重启)", "Manual Stop"), ActionType.ROOT_ACTION, "svc:sshd-stop", false));
            if (stack == BootstrapPlan.StackMode.LEGACY_OP12 || stack == BootstrapPlan.StackMode.NONE) {
                actions.add(new EntryAction(I18n.t("手动恢复自愈", "Recover & Reset"), ActionType.ROOT_ACTION, "watch:recover:ssh", false));
                actions.add(new EntryAction(I18n.t("巡检事件", "Watch Events"), ActionType.ROOT_ACTION, "watch:events", false));
            }
        }

        return new ServiceGuide(
                "sshd", title,
                shizuku
                        ? I18n.t("免 Root 模式下请直接在 Termux 中运行 sshd（端口 8022，仅公钥认证），App 不代管 Root SSH 守护。",
                                "In non-Root mode, run sshd directly inside Termux (port 8022, pubkey-only); App does not manage Root sshd.")
                        : I18n.t("常驻手机端的加密 SSH/SFTP 守护进程（端口 8022，仅公钥认证），支持 PC 终端与 IDE 远程接入。",
                                "Persistent OpenSSH/SFTP daemon on port 8022 (pubkey-only) for remote terminal and IDE workflows."),
                I18n.t("用于 PC 远程运维手机、SFTP 传文件或搭配 tmux 保持长任务不断线；手动停止会跨重启生效。",
                        "Use for desktop remote admin, SFTP transfers, and persistent tmux sessions; Manual Stop persists across reboots."),
                Arrays.asList(
                        I18n.t("本地/USB 接入：配合 ADB 端口转发或本机客户端连接端口 8022。",
                                "Local/USB link: connect on port 8022 via ADB forward or local client."),
                        hasTsIp
                                ? I18n.t("无线直连：Tailscale 组网已就绪，点击「复制无线地址」获取 SSH 命令（含敏感信息确认，端口 8022）。",
                                        "Wireless link: Tailscale connected; tap Copy Mesh Cmd below (sensitive copy confirmation, port 8022).")
                                : I18n.t("无线直连：等待 Tailscale 地址分配后，即可在组网内通过 SSH（端口 8022）接入。",
                                        "Wireless link: wait for Tailscale IP assignment before connecting over SSH (port 8022)."),
                        I18n.t("会话保持：搭配 tmux new-session -A -s workstation 锁屏不中断。",
                                "Persistent session: use tmux new-session -A -s workstation.")
                ),
                actions,
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildScrcpy(String title) {
        return new ServiceGuide(
                "scrcpy", title,
                I18n.t("在后台创建独立 2K/1080p 虚拟屏并以 H.265 串流至 Windows，支持 UHID 键鼠，手机本屏独立不受干扰。",
                        "Spawns an off-screen 2K/1080p virtual display streamed over H.265 with UHID keyboard/mouse input."),
                I18n.t("按需从电脑大屏操作手机多窗口；启动自动申请 desktop 租约切入性能站档，关闭自动回收。",
                        "On-demand desktop multitasking for mobile apps; acquires desktop lease for Workstation profile and releases on exit."),
                Arrays.asList(
                        I18n.t("PC 启动：运行 op12-ctl desktop 或在 http://127.0.0.1:18080 一键拉起。",
                                "Launch from PC: run op12-ctl desktop or open http://127.0.0.1:18080."),
                        I18n.t("租约互斥：自动持有 desktop 租约，避免与视频转码争抢调频档位。",
                                "Lease guard: holds desktop lease to prevent profile conflicts with transcoding.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("复制桌面命令", "Copy Desktop Cmd"), ActionType.COPY_TEXT, "op12-ctl desktop", true),
                        new EntryAction(I18n.t("复制控制台地址", "Copy Deck URL"), ActionType.COPY_TEXT, "http://127.0.0.1:18080", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildSyncthing(String title, boolean running, String stId, BootstrapPlan.StackMode stack) {
        List<EntryAction> actions = new ArrayList<>(7);
        actions.add(new EntryAction(I18n.t("打开 Web 控制台", "Open Web UI"), ActionType.OPEN_URL, "http://127.0.0.1:8384", true));
        actions.add(new EntryAction(I18n.t("查看同步日志", "Sync Log"), ActionType.ROOT_ACTION, "log:syncthing", false));
        actions.add(new EntryAction(I18n.t("复制节点 ID", "Copy Node ID"), ActionType.COPY_TEXT, stId.isEmpty() ? "(none)" : stId, false));
        actions.add(new EntryAction(running ? I18n.t("重启同步服务", "Restart Sync") : I18n.t("启动同步服务", "Start Sync"),
                ActionType.ROOT_ACTION, running ? "svc:syncthing-restart" : "svc:syncthing-start", false));
        actions.add(new EntryAction(I18n.t("手动停止 (跨重启)", "Manual Stop"), ActionType.ROOT_ACTION, "svc:syncthing-stop", false));
        if (stack == BootstrapPlan.StackMode.LEGACY_OP12 || stack == BootstrapPlan.StackMode.NONE) {
            actions.add(new EntryAction(I18n.t("手动恢复自愈", "Recover & Reset"), ActionType.ROOT_ACTION, "watch:recover:sync", false));
            actions.add(new EntryAction(I18n.t("巡检事件", "Watch Events"), ActionType.ROOT_ACTION, "watch:events", false));
        }
        return new ServiceGuide(
                "syncthing", title,
                I18n.t("端到端加密去中心化同步引擎（v2.2.0），在手机、PC 与 NAS 间点对点同步，无第三方云中转。",
                        "End-to-end encrypted P2P mesh file synchronization across phone, desktop, and NAS with zero cloud middleman."),
                I18n.t("将本机存储作为随身同步节点；PC 推送笔记前协调暂停、完成后恢复；手动停止会跨重启生效。",
                        "Turns local storage into a portable sync node; pauses during Obsidian pushes and respects persistent manual stop."),
                Arrays.asList(
                        I18n.t("本机管理：点「打开 Web 控制台」直接查看同步目录、连接对端与实时速率。",
                                "Local console: tap Open Web UI to inspect folders, peers, and sync rate."),
                        I18n.t("节点配对：点击「复制节点 ID」（含敏感确认）并粘贴到对端 Syncthing 完成配对。",
                                "Pair peer: tap Copy Node ID (with sensitive confirmation) and add it on your PC or NAS.")
                ),
                actions,
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildObsidian(String title) {
        return new ServiceGuide(
                "obsidian", title,
                I18n.t("Windows 知识库的本地只读/同步镜像（/sdcard/Workstation/obsidian_mirror），配套 W04 手机本地单向版本快照（/sdcard/Workstation/backups/local）。",
                        "Local Obsidian vault mirror (/sdcard/Workstation/obsidian_mirror) paired with W04 phone-local one-way versioned snapshots (/sdcard/Workstation/backups/local)."),
                I18n.t("先「预览差异」再「创建快照」（不传播删除），并可随时演练「恢复至新目录」校验 SHA-256；本地备份状态不等于已完成恢复，远端服务器传输需另行授权配置。",
                        "Preview diffs before creating immutable local snapshots (no delete propagation) and drill SHA-256 verified restores into empty directories; snapshot presence is never treated as a completed restore, and remote transfer stays disabled unless configured."),
                Arrays.asList(
                        I18n.t("PC 推送至手机：Windows 运行 op12-ctl sync-push 将主库同步到 obsidian_mirror。",
                                "Push from PC: run op12-ctl sync-push on Windows to sync the vault to obsidian_mirror."),
                        I18n.t("本地快照与恢复演练：在上方「备份恢复 W04」预览差异、创建快照，并演练恢复至新空目录（绝不覆盖源目录）。",
                                "Local snapshots & drill: in Backup W04 above, preview diffs, create snapshots, and drill restore into a fresh empty directory (source untouched)."),
                        I18n.t("手机拉回 PC：移动端编辑后运行 op12-ctl sync-pull 回写主库，或点「近期笔记」核验改动。",
                                "Pull to PC: run op12-ctl sync-pull after mobile edits, or tap Recent Notes to inspect changes.")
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
        boolean hasTsIp = !tsIp.isEmpty();
        String url = hasTsIp ? ("http://" + tsIp + ":8088") : "";
        List<EntryAction> actions = new ArrayList<>(4);
        actions.add(new EntryAction(running ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"),
                ActionType.ROOT_ACTION, running ? "svc:fileshare-stop" : "svc:fileshare-start", true));
        actions.add(new EntryAction(I18n.t("查看共享目录", "List Shared"), ActionType.ROOT_ACTION, "fileshare:list", false));
        if (hasTsIp) {
            actions.add(new EntryAction(I18n.t("浏览器打开", "Open in Browser"), ActionType.OPEN_URL, url, false));
            actions.add(new EntryAction(I18n.t("复制网关地址", "Copy URL"), ActionType.COPY_TEXT, url, false));
        }

        return new ServiceGuide(
                "fileshare", title,
                hasTsIp
                        ? I18n.t("按需启停的私有 HTTP 文件网关，严格绑定至 Tailscale 加密虚拟网卡（端口 8088，已就绪），不向公网与普通 Wi-Fi 暴露。",
                                "On-demand HTTP file gateway strictly bound to the Tailscale mesh interface (port 8088, ready), never exposed to public or regular Wi-Fi.")
                        : I18n.t("按需启停的私有 HTTP 文件网关，严格绑定至 Tailscale 加密虚拟网卡（等待 Tailscale 地址分配，端口 8088），不向公网与普通 Wi-Fi 暴露。",
                                "On-demand HTTP file gateway strictly bound to Tailscale interface (wait for Tailscale IP assignment, port 8088), never exposed to public or regular Wi-Fi."),
                I18n.t("免插线跨设备高速下载 /sdcard/Workstation/shared 中的共享与转码成品，用完即停零常驻功耗。",
                        "Wirelessly pull files from /sdcard/Workstation/shared on Tailscale peers, then shut down cleanly for zero idle overhead."),
                Arrays.asList(
                        I18n.t("放入共享目录：将需分享的文件放到 /sdcard/Workstation/shared，点击「查看共享目录」确认后开启。",
                                "Stage files: place files in /sdcard/Workstation/shared, inspect via List Shared, then start the gateway."),
                        hasTsIp
                                ? I18n.t("跨端访问：点击「浏览器打开」或「复制网关地址」在组网设备访问，传输结束后点击停止。",
                                        "Browse & stop: use Open in Browser or Copy URL on mesh peers, then stop to release resources.")
                                : I18n.t("跨端访问：等待 Tailscale 地址分配后即可通过私有网关访问（端口 8088），结束后点击停止。",
                                        "Browse & stop: wait for Tailscale IP assignment before opening the private gateway (port 8088), then stop to release resources.")
                ),
                actions,
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildMediaCodec(String title) {
        return new ServiceGuide(
                "mediacodec", title,
                I18n.t("W02 持久化 MediaCodec 硬件转码队列（支持 HEVC / H.264，禁用 AV1），由独立后台执行器以 Termux UID 运行，退出 App 或断开 ADB 不中断。",
                        "W02 persistent MediaCodec transcode queue (HEVC / H.264, AV1 disabled) run by an isolated Termux-UID worker independent of UI/ADB lifecycles."),
                I18n.t("从 /sdcard/Workstation/media/in 手动勾选单文件或冻结批量清单提交，经 ffprobe 核验后无覆盖发布到 /sdcard/Workstation/media/out。",
                        "Explicitly select single or frozen-batch inputs from /sdcard/Workstation/media/in; verified via ffprobe and published non-overwriting to /sdcard/Workstation/media/out."),
                Arrays.asList(
                        I18n.t("准备与勾选：将待转码视频放入 /sdcard/Workstation/media/in，点「刷新队列」后手动勾选目标文件（安全策略禁止默认全选）并确认参数提交。",
                                "Stage & select: put videos in /sdcard/Workstation/media/in, tap Refresh, explicitly select files (auto-select disabled), confirm params, and submit."),
                        I18n.t("状态分账：支持随时取消/重试、按请求绑定快照生成媒体清单，并分开呈现编码完成、报告绑定与传输确认状态。",
                                "Separated status: cancel/retry safely, generate request-bound media reports, and track encode, report, and transfer states independently.")
                ),
                Arrays.asList(
                        new EntryAction(I18n.t("探测硬件编码器", "Probe Encoders"), ActionType.ROOT_ACTION, "tcq:probe", true),
                        new EntryAction(I18n.t("生成媒体清单", "Media Report"), ActionType.ROOT_ACTION, "deb:media-report", false),
                        new EntryAction(I18n.t("检查媒体目录", "Inspect Media"), ActionType.ROOT_ACTION, "media:list", false),
                        new EntryAction(I18n.t("对账队列状态", "Reconcile Queue"), ActionType.ROOT_ACTION, "tcq:reconcile", false),
                        new EntryAction(I18n.t("复制控制台地址", "Copy Deck URL"), ActionType.COPY_TEXT, "http://127.0.0.1:18080", false)
                ),
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildAuto(String title, boolean running, BootstrapPlan.StackMode stack) {
        boolean shizuku = stack == BootstrapPlan.StackMode.SHIZUKU_SHELL;
        List<EntryAction> actions = shizuku
                ? Collections.emptyList()
                : Arrays.asList(
                        new EntryAction(I18n.t("查看调度日志", "Scheduler Log"), ActionType.ROOT_ACTION, "log:auto", true),
                        new EntryAction(running ? I18n.t("手动停止 (跨重启)", "Manual Stop") : I18n.t("启动调度器", "Start Engine"),
                                ActionType.ROOT_ACTION, running ? "svc:auto-stop" : "svc:auto-start", false),
                        new EntryAction(I18n.t("手动恢复自愈", "Recover & Reset"), ActionType.ROOT_ACTION, "watch:recover:auto", false),
                        new EntryAction(I18n.t("巡检事件", "Watch Events"), ActionType.ROOT_ACTION, "watch:events", false)
                );
        return new ServiceGuide(
                "op12_auto", title,
                shizuku
                        ? I18n.t("免 Root 模式不支持内核调频调度器，改由软件级高温降载守护保护。",
                                "Kernel frequency scheduler requires Root; non-Root mode uses soft thermal shedding.")
                        : I18n.t("每 30 秒巡检活跃租约、虚拟显示、转码进程与电量，自动在均衡 / 性能站 / 节能三档间平滑切换。",
                                "30-second telemetry loop coordinating Balanced / Workstation / Powersave profiles from active leases and battery."),
                I18n.t("投屏与转码自动升至性能站，空闲自动回落，低电量优先保续航；如需固定档位可在「控制」页手动锁定。",
                        "Hands-free workload scaling with manual lock override available in the Control tab."),
                Arrays.asList(
                        I18n.t("自动托管：保持常驻即可按活跃租约响应负载变化；「手动停止」属高风险操作并跨重启生效。",
                                "Autopilot: keep running for lease-driven scaling; Manual Stop is high-risk and persists across reboots."),
                        I18n.t("日志审计：点击「查看调度日志」核对最近档位切换原因与时间。",
                                "Audit log: tap Scheduler Log to review recent profile transitions.")
                ),
                actions,
                Collections.emptyList(), false
        );
    }

    private static ServiceGuide buildGuard(String title) {
        return new ServiceGuide(
                "guard", title,
                I18n.t("长时插电运行核心保护阀：目标 80% 暂停充电，壳温 43.5°C 或电池 42°C 时触发软限频信号，回落至 39.5°C 以下自动解除。",
                        "Thermal & battery safety daemon: targets 80% charge limit and signals soft CPU cap at 43.5C shell / 42C battery, recovering below 39.5C."),
                I18n.t("与 op12_perf 及重任务队列协同让路：高温时超大核暂降至 2.69GHz 并延缓重型任务，降温自动恢复 3.30GHz。",
                        "Coordinates with op12_perf and heavy queues: caps Prime X4 core under load and defers heavy jobs until cool."),
                Arrays.asList(
                        I18n.t("开机常驻：概览页热力学曲线上的红虚线即 43.5°C 软限频警戒线。",
                                "Always-on: dashed red line on the Overview thermal chart marks the 43.5C cap threshold."),
                        I18n.t("记录核验：点击「查看温控日志」核对限充与限频触发历史。",
                                "Verify history: tap Thermal Log to audit charge limit and thermal cap events.")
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
                I18n.t("预留的离线端侧推理节点（llama.cpp / whisper.cpp），面向 Adreno Vulkan 与 16GB 内存设计，当前按计划暂缓部署。",
                        "Reserved offline local LLM & ASR inference node (llama.cpp / whisper.cpp) targeting Adreno Vulkan; currently deferred by plan."),
                I18n.t("端口 8080、clang 21 与 ~/workstation/models 目录已无冲突预留，未部署前不会显示虚假在线状态。",
                        "Port 8080, clang 21, and ~/workstation/models are reserved conflict-free; status stays honestly deferred until deployed."),
                Arrays.asList(
                        I18n.t("当前未部署，计划使用端口 8080。",
                                "Not deployed. Planned port: 8080."),
                        I18n.t("后续接入：待 GGUF 模型文件就位并完成部署后，即可在此页监控推理吞吐。",
                                "Future activation: deploy once GGUF models are staged to monitor throughput here.")
                ),
                Collections.emptyList(), Collections.emptyList(), false
        );
    }
}
