package com.op12.workstation.domain;

import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.ServiceItem.Group;
import com.op12.workstation.model.ServiceItem.State;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java local search and status filtering engine for the 10 EdgeNode services.
 * Zero android.* dependencies so every query, alias, bilingual, stale, and empty-state rule
 * stays deterministically unit-testable on JDK 17.
 */
public final class ServiceFilter {
    public enum StatusFilter {
        ALL,
        RUNNING,
        STANDBY,
        ATTENTION;

        public static StatusFilter fromSegmentIndex(int idx) {
            return switch (idx) {
                case 1 -> RUNNING;
                case 2 -> STANDBY;
                default -> ALL;
            };
        }

        public int toSegmentIndex() {
            return switch (this) {
                case RUNNING -> 1;
                case STANDBY -> 2;
                default -> 0;
            };
        }
    }

    public static final class Criteria {
        public static final Criteria DEFAULT = new Criteria("", StatusFilter.ALL);

        public final String rawQuery;
        public final String normalizedQuery;
        public final StatusFilter statusFilter;

        public Criteria(String rawQuery, StatusFilter statusFilter) {
            this.rawQuery = rawQuery == null ? "" : rawQuery;
            this.normalizedQuery = normalizeQuery(this.rawQuery);
            this.statusFilter = statusFilter == null ? StatusFilter.ALL : statusFilter;
        }

        public boolean hasQuery() {
            return !normalizedQuery.isEmpty();
        }

        public boolean hasStatusFilter() {
            return statusFilter != StatusFilter.ALL;
        }

        public boolean hasAnyFilter() {
            return hasQuery() || hasStatusFilter();
        }

        public boolean isDefault() {
            return !hasAnyFilter();
        }

        public Criteria withQuery(String nextQuery) {
            return new Criteria(nextQuery, statusFilter);
        }

        public Criteria withStatusFilter(StatusFilter nextStatus) {
            return new Criteria(rawQuery, nextStatus);
        }

        public Criteria clearQuery() {
            return hasQuery() ? new Criteria("", statusFilter) : this;
        }

        public Criteria resetStatusFilter() {
            return hasStatusFilter() ? new Criteria(rawQuery, StatusFilter.ALL) : this;
        }

        public Criteria resetAll() {
            return DEFAULT;
        }
    }

    public static final class Result {
        public final List<ServiceItem> items;
        public final Set<String> matchedIds;
        public final Criteria criteria;
        public final int totalCount;
        public final int matchedCount;
        public final int totalRunningCount;
        public final int totalStandbyCount;
        public final int totalAttentionCount;
        public final int queryAllCount;
        public final int queryRunningCount;
        public final int queryStandbyCount;
        public final int queryAttentionCount;
        public final boolean isEmpty;
        public final boolean recoverableEmpty;
        private final Map<Group, Integer> groupCounts;

        Result(
                List<ServiceItem> items,
                Set<String> matchedIds,
                Criteria criteria,
                int totalCount,
                int totalRunningCount,
                int totalStandbyCount,
                int totalAttentionCount,
                int queryAllCount,
                int queryRunningCount,
                int queryStandbyCount,
                int queryAttentionCount,
                Map<Group, Integer> groupCounts
        ) {
            this.items = Collections.unmodifiableList(items);
            this.matchedIds = Collections.unmodifiableSet(matchedIds);
            this.criteria = criteria;
            this.totalCount = totalCount;
            this.matchedCount = items.size();
            this.totalRunningCount = totalRunningCount;
            this.totalStandbyCount = totalStandbyCount;
            this.totalAttentionCount = totalAttentionCount;
            this.queryAllCount = queryAllCount;
            this.queryRunningCount = queryRunningCount;
            this.queryStandbyCount = queryStandbyCount;
            this.queryAttentionCount = queryAttentionCount;
            this.isEmpty = items.isEmpty();
            this.recoverableEmpty = this.isEmpty && totalCount > 0 && criteria.hasAnyFilter();
            this.groupCounts = groupCounts;
        }

        public boolean containsId(String serviceId) {
            return serviceId != null && matchedIds.contains(serviceId);
        }

        public int countInGroup(Group group) {
            if (group == null) return 0;
            Integer count = groupCounts.get(group);
            return count == null ? 0 : count;
        }
    }

    private static final Map<String, String> SERVICE_CATALOG_INDEX = buildCatalogIndex();

    private ServiceFilter() {}

    public static boolean isRunning(State state) {
        return state == State.RUNNING || state == State.ACTIVE;
    }

    public static boolean isAttention(State state) {
        return state == State.ALERT || state == State.STOPPED;
    }

    public static boolean matchesStatus(State state, StatusFilter filter) {
        StatusFilter effective = filter == null ? StatusFilter.ALL : filter;
        return switch (effective) {
            case ALL -> true;
            case RUNNING -> isRunning(state);
            case STANDBY -> !isRunning(state);
            case ATTENTION -> isAttention(state);
        };
    }

    public static String normalizeQuery(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        String unified = query.replace('\u3000', ' ').trim().toLowerCase(Locale.ROOT);
        if (unified.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(unified.length());
        boolean prevSpace = false;
        for (int i = 0; i < unified.length(); i++) {
            char c = unified.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!prevSpace) {
                    sb.append(' ');
                    prevSpace = true;
                }
            } else {
                sb.append(c);
                prevSpace = false;
            }
        }
        return sb.toString();
    }

    public static boolean matchesQuery(ServiceItem item, String query) {
        if (item == null) {
            return false;
        }
        String normalized = normalizeQuery(query);
        if (normalized.isEmpty()) {
            return true;
        }
        String[] tokens = normalized.split(" ");
        return matchesTokens(item, tokens);
    }

    public static Result filter(List<ServiceItem> items, String query, StatusFilter statusFilter) {
        return filter(items, new Criteria(query, statusFilter));
    }

    public static Result filter(List<ServiceItem> items, Criteria criteria) {
        Criteria effective = criteria == null ? Criteria.DEFAULT : criteria;
        String[] tokens = effective.hasQuery() ? effective.normalizedQuery.split(" ") : new String[0];

        List<ServiceItem> matched = new ArrayList<>();
        Set<String> matchedIds = new LinkedHashSet<>();
        Map<Group, Integer> groupCounts = new EnumMap<>(Group.class);

        int totalCount = 0;
        int totalRunning = 0;
        int totalStandby = 0;
        int totalAttention = 0;
        int queryAll = 0;
        int queryRunning = 0;
        int queryStandby = 0;
        int queryAttention = 0;

        if (items != null) {
            for (ServiceItem item : items) {
                if (item == null) continue;
                totalCount++;
                boolean running = isRunning(item.state);
                boolean attention = isAttention(item.state);
                if (running) {
                    totalRunning++;
                } else {
                    totalStandby++;
                }
                if (attention) {
                    totalAttention++;
                }

                boolean queryOk = tokens.length == 0 || matchesTokens(item, tokens);
                if (queryOk) {
                    queryAll++;
                    if (running) {
                        queryRunning++;
                    } else {
                        queryStandby++;
                    }
                    if (attention) {
                        queryAttention++;
                    }
                    if (matchesStatus(item.state, effective.statusFilter)) {
                        matched.add(item);
                        matchedIds.add(item.id);
                        groupCounts.merge(item.group, 1, Integer::sum);
                    }
                }
            }
        }

        return new Result(
                matched,
                matchedIds,
                effective,
                totalCount,
                totalRunning,
                totalStandby,
                totalAttention,
                queryAll,
                queryRunning,
                queryStandby,
                queryAttention,
                groupCounts
        );
    }

    private static boolean matchesTokens(ServiceItem item, String[] tokens) {
        String corpus = buildSearchCorpus(item);
        for (String token : tokens) {
            if (!token.isEmpty() && !corpus.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private static String buildSearchCorpus(ServiceItem item) {
        StringBuilder sb = new StringBuilder(256);
        appendNormalized(sb, item.id);
        appendNormalized(sb, item.name);
        appendNormalized(sb, item.summary);
        appendNormalized(sb, item.detail);
        appendNormalized(sb, item.statusLabel);
        appendNormalized(sb, groupKeywords(item.group));
        String staticKeywords = SERVICE_CATALOG_INDEX.get(item.id);
        if (staticKeywords != null) {
            sb.append(' ').append(staticKeywords);
        }
        return sb.toString();
    }

    private static void appendNormalized(StringBuilder sb, String value) {
        if (value == null || value.isEmpty()) return;
        if (sb.length() > 0) sb.append(' ');
        sb.append(value.toLowerCase(Locale.ROOT));
    }

    private static String groupKeywords(Group group) {
        if (group == null) return "";
        return switch (group) {
            case RUNTIME -> "核心运行时 core runtime";
            case PIPELINE -> "数据与媒体管线 data & media pipelines";
            case GOVERNANCE -> "系统治理与预留 system governance";
        };
    }

    private static Map<String, String> buildCatalogIndex() {
        Map<String, String> m = new HashMap<>(16);
        m.put("debian",
                "debian 13.3 容器引擎 runtime linux chroot container rootfs arm64 python python3 apt "
                        + "namespace 隔离 命名空间 离线计算 计算 笔记检索 巡检 deb shell bash proot w01 w03");
        m.put("sshd",
                "openssh 安全终端 daemon ssh sshd sftp scp terminal shell 8022 pubkey 公钥 "
                        + "tmux vscode 远程 运维 传文件 终端");
        m.put("scrcpy",
                "无线桌面串流引擎 display stream scrcpy desktop virtual display vdisplay 虚拟屏 "
                        + "投屏 串流 桌面 2k 1080p h265 h.265 uhid 键鼠 多窗口");
        m.put("syncthing",
                "syncthing 分布式同步 mesh sync p2p 8384 22000 nas 同步 点对点 去中心化 加密同步 节点配对");
        m.put("obsidian",
                "obsidian 知识库节点 vault node notes markdown md mirror 知识库 笔记 镜像 "
                        + "backup restore snapshot 备份 恢复 快照 冲突 w01 w04");
        m.put("fileshare",
                "tailscale 内网文件网关 file gateway fileshare ts mesh http 8088 shared share "
                        + "文件网关 文件共享 内网 组网 无线 传输 下载 共享目录");
        m.put("mediacodec",
                "mediacodec 硬件转码 transcoder transcode media ffmpeg ffprobe hevc h264 h.264 "
                        + "h265 h.265 video encode encoder queue tcq 转码 视频 编码 压制 队列 媒体 w02");
        m.put("op12_auto",
                "op12_auto op12-auto 自适应性能调度器 adaptive profile engine auto perf scheduler "
                        + "uclamp walt lease workstation balanced powersave 性能 调度 调频 租约 均衡 性能站 节能");
        m.put("guard",
                "guard 温控与限充守护 thermal & charge guard thermal temp temperature charge battery "
                        + "batt throttle 80% 43.5 43.5c 42c x4 温控 温度 限充 充电 电池 限频 壳温 保护 守护");
        m.put("ai_inference",
                "ai_inference ai-inference ai 端侧推理引擎 edge inference engine llm asr llama llama.cpp "
                        + "whisper whisper.cpp gguf vulkan adreno 8080 model models 推理 端侧 大模型 语音 模型 离线推理");
        return Collections.unmodifiableMap(m);
    }
}
