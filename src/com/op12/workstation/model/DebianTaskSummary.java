package com.op12.workstation.model;

import static com.op12.workstation.model.ModelParse.canCancelState;
import static com.op12.workstation.model.ModelParse.canRetryState;
import static com.op12.workstation.model.ModelParse.decodeB64;
import static com.op12.workstation.model.ModelParse.nonNull;
import static com.op12.workstation.model.ModelParse.parseInt;
import static com.op12.workstation.model.ModelParse.parseKvLines;
import static com.op12.workstation.model.ModelParse.parseLong;

import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class DebianTaskSummary {
    public static final Set<String> ALLOWLISTED_TEMPLATES = Set.of(
            "selftest", "notes_index", "notes_query", "media_report",
            "csv_summary", "json_validate", "sqlite_query", "backup_manifest"
    );

    public static final DebianTaskSummary ABSENT = new DebianTaskSummary(
            false, false, false, false, -1, 0, 0, 0, 0, 0, 0, "", "IDLE", "idle", ""
    );

    public final boolean capable;
    public final boolean fresh;
    public final boolean privacyHardened;
    public final boolean workerAlive;
    public final int ageSec;
    public final int queued;
    public final int waiting;
    public final int running;
    public final int done;
    public final int failed;
    public final int cancelled;
    public final String activeId;
    public final String activeState;
    public final String activeReason;
    public final String activeTemplate;

    public DebianTaskSummary(
            boolean capable,
            boolean fresh,
            boolean privacyHardened,
            boolean workerAlive,
            int ageSec,
            int queued,
            int waiting,
            int running,
            int done,
            int failed,
            int cancelled,
            String activeId,
            String activeState,
            String activeReason,
            String activeTemplate
    ) {
        this.capable = capable;
        this.fresh = fresh;
        this.privacyHardened = privacyHardened;
        this.workerAlive = workerAlive;
        this.ageSec = ageSec;
        this.queued = Math.max(0, queued);
        this.waiting = Math.max(0, waiting);
        this.running = Math.max(0, running);
        this.done = Math.max(0, done);
        this.failed = Math.max(0, failed);
        this.cancelled = Math.max(0, cancelled);
        this.activeId = nonNull(activeId, "");
        this.activeState = nonNull(activeState, "IDLE");
        this.activeReason = nonNull(activeReason, "idle");
        this.activeTemplate = nonNull(activeTemplate, "");
    }

    public static DebianTaskSummary parse(Map<String, String> kv) {
        if (kv == null || kv.isEmpty()) return ABSENT;
        if (!"1".equals(kv.get("DEBTASK_CAP"))) return ABSENT;
        int age = kv.containsKey("DEBTASK_AGE") ? parseInt(kv.get("DEBTASK_AGE"), -1) : 0;
        boolean fresh = !"0".equals(kv.get("DEBTASK_FRESH")) && age >= 0;
        if (!fresh) {
            return new DebianTaskSummary(
                    true, false, "1".equals(kv.get("DEBTASK_PRIV_V")), false, age,
                    0, 0, 0, 0, 0, 0,
                    "", "UNVERIFIED", nonNull(kv.get("DEBTASK_ACTIVE_REASON"), "boot_mismatch"), ""
            );
        }
        return new DebianTaskSummary(
                true,
                true,
                "1".equals(kv.get("DEBTASK_PRIV_V")),
                "1".equals(kv.get("DEBTASK_WORKER")),
                age,
                parseInt(kv.get("DEBTASK_QUEUED"), 0),
                parseInt(kv.get("DEBTASK_WAITING"), 0),
                parseInt(kv.get("DEBTASK_RUNNING"), 0),
                parseInt(kv.get("DEBTASK_DONE"), 0),
                parseInt(kv.get("DEBTASK_FAILED"), 0),
                parseInt(kv.get("DEBTASK_CANCELLED"), 0),
                nonNull(kv.get("DEBTASK_ACTIVE_ID"), ""),
                nonNull(kv.get("DEBTASK_ACTIVE_STATE"), "IDLE"),
                nonNull(kv.get("DEBTASK_ACTIVE_REASON"), "idle"),
                nonNull(kv.get("DEBTASK_ACTIVE_TPL"), "")
        );
    }

    public static String buildRequestSignature(String template, String srcRoot, String filesCsv, String argsJson, boolean scanMd) {
        return nonNull(template, "") + "|" + nonNull(srcRoot, "") + "|" + nonNull(filesCsv, "")
                + "|" + nonNull(argsJson, "{}") + "|" + (scanMd ? "1" : "0");
    }

    public static boolean isTemplateAllowed(String template) {
        return template != null && ALLOWLISTED_TEMPLATES.contains(template);
    }

    public static String stateLabel(String state) {
        return switch (nonNull(state, "IDLE")) {
            case "QUEUED" -> I18n.t("排队中", "Queued");
            case "WAITING" -> I18n.t("等待条件", "Waiting");
            case "RUNNING" -> I18n.t("执行中", "Running");
            case "CANCELLING" -> I18n.t("取消中", "Cancelling");
            case "SUCCEEDED" -> I18n.t("已完成", "Completed");
            case "FAILED" -> I18n.t("失败", "Failed");
            case "INTERRUPTED" -> I18n.t("已中断", "Interrupted");
            case "CANCELLED" -> I18n.t("已取消", "Cancelled");
            case "UNVERIFIED" -> I18n.t("待核验", "Pending Check");
            default -> I18n.t("空闲", "Idle");
        };
    }

    public static boolean isPreviewTruncated(String rawPreview) {
        return rawPreview != null && (rawPreview.contains("\nTRUNCATED=1\n") || rawPreview.startsWith("TRUNCATED=1\n"));
    }

    private static final Pattern JSON_TASK_OK = Pattern.compile("\"task_succeeded\"\\s*:\\s*true");
    private static final Pattern JSON_VALID_TRUE = Pattern.compile("\"valid\"\\s*:\\s*true");
    private static final Pattern JSON_VALID_FALSE = Pattern.compile("\"valid\"\\s*:\\s*false");
    private static final Pattern JSON_MISSING_COL = Pattern.compile("\"missing_column\"\\s*:\\s*true");

    /** W03.2: Annotate verified task previews clearly distinguishing task completion vs invalid input JSON / truncation. */
    public static String formatStructuredPreview(String rawPreview) {
        if (rawPreview == null || rawPreview.isEmpty()) return "";
        StringBuilder prefix = new StringBuilder();
        if (JSON_TASK_OK.matcher(rawPreview).find() && JSON_VALID_FALSE.matcher(rawPreview).find()) {
            prefix.append(I18n.t(
                    "[状态提示] 校验任务已完成 (SUCCEEDED)，但输入 JSON 不合法（详见下方行号与错误）。\n",
                    "[Status] Validation task SUCCEEDED, input JSON is INVALID (see line/error below).\n"));
        } else if (JSON_TASK_OK.matcher(rawPreview).find() && JSON_VALID_TRUE.matcher(rawPreview).find()) {
            prefix.append(I18n.t(
                    "[状态提示] 校验任务已完成 (SUCCEEDED)，输入 JSON 合法。\n",
                    "[Status] Validation task SUCCEEDED, input JSON is VALID.\n"));
        }
        if (JSON_MISSING_COL.matcher(rawPreview).find()) {
            prefix.append(I18n.t(
                    "[参数提示] 指定的聚合列不存在于 CSV 表头中，未计入有效数值。\n",
                    "[Notice] Requested sum column is missing from CSV headers.\n"));
        }
        if (isPreviewTruncated(rawPreview)) {
            prefix.append(I18n.t(
                    "[截断提示] 产物超过 12 KiB 预览上限，下方仅显示已校验前段。\n",
                    "[Truncated] Output exceeds 12 KiB preview cap; showing verified prefix.\n"));
        }
        return prefix.length() == 0 ? rawPreview : (prefix + "\n" + rawPreview);
    }

    public static final class ScopeEntry {
        public final String rootId;
        public final String relSubdir;
        public final boolean sample;

        public ScopeEntry(String rootId, String relSubdir, boolean sample) {
            this.rootId = nonNull(rootId, "");
            this.relSubdir = relSubdir == null ? "" : relSubdir;
            this.sample = sample;
        }

        public String fullPath() {
            if ("notes_scope".equals(rootId)) return "/sdcard/Workstation/notes_scope";
            if ("obsidian_mirror".equals(rootId) && !relSubdir.isEmpty() && !relSubdir.contains("..") && !relSubdir.contains("/")) {
                return "/sdcard/Workstation/obsidian_mirror/" + relSubdir;
            }
            return "";
        }

        public String displayLabel() {
            if (sample) return I18n.t("测试样例 (notes_scope)", "Sample (notes_scope)");
            return "obsidian_mirror/" + relSubdir;
        }
    }

    public static List<ScopeEntry> parseScopes(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<ScopeEntry> out = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            if (!line.startsWith("SCOPE|")) continue;
            String[] p = line.split("\\|", -1);
            if (p.length < 4) continue;
            String rootId = p[1];
            String rel = "";
            if (!p[2].isEmpty()) {
                rel = decodeB64(p[2]);
                if (rel.isEmpty()) continue;
            }
            if (rel.contains("..") || rel.contains("/")) continue;
            boolean isSample = "SAMPLE".equals(p[3]);
            ScopeEntry entry = new ScopeEntry(rootId, rel, isSample);
            if (!entry.fullPath().isEmpty()) out.add(entry);
        }
        return out;
    }

    public static final class ScopeInspection {
        public final boolean ok;
        public final int fileCount;
        public final long totalBytes;
        public final int excludedCount;
        public final long maxInputBytes;
        public final boolean overQuota;

        public ScopeInspection(boolean ok, int fileCount, long totalBytes, int excludedCount, long maxInputBytes, boolean overQuota) {
            this.ok = ok;
            this.fileCount = Math.max(0, fileCount);
            this.totalBytes = Math.max(0L, totalBytes);
            this.excludedCount = Math.max(0, excludedCount);
            this.maxInputBytes = Math.max(0L, maxInputBytes);
            this.overQuota = overQuota;
        }

        public String summaryLine() {
            if (!ok) return I18n.t("未能核验范围", "Scope unverified");
            String kb = String.format(Locale.US, "%.1f KB", totalBytes / 1024.0);
            String q = overQuota ? I18n.t(" · 超出 64MB 上限", " · OVER 64MB CAP") : I18n.t(" · 限额内", " · within cap");
            return String.format(Locale.US, I18n.t("%d 篇 .md · %s · 已排除 %d 项%s", "%d .md · %s · %d excluded%s"),
                    fileCount, kb, excludedCount, q);
        }
    }

    public static ScopeInspection parseScopeInspection(String raw) {
        if (raw == null || !raw.contains("SCOPE_OK=1")) return new ScopeInspection(false, 0, 0, 0, 67108864L, false);
        Map<String, String> kv = parseKvLines(raw);
        return new ScopeInspection(
                true,
                parseInt(kv.get("FILE_COUNT"), 0),
                parseLong(kv.get("TOTAL_BYTES"), 0L),
                parseInt(kv.get("EXCLUDED_COUNT"), 0),
                parseLong(kv.get("MAX_INPUT_BYTES"), 67108864L),
                "1".equals(kv.get("OVER_QUOTA"))
        );
    }

    public static final class ComputeFileEntry {
        public final String name;
        public final long sizeBytes;
        public final String kind;

        public ComputeFileEntry(String name, long sizeBytes, String kind) {
            this.name = nonNull(name, "");
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.kind = nonNull(kind, "");
        }
    }

    public static List<ComputeFileEntry> parseComputeFiles(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<ComputeFileEntry> out = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            if (!line.startsWith("FILE|")) continue;
            String[] p = line.split("\\|", -1);
            if (p.length < 4) continue;
            String name = decodeB64(p[1]);
            if (name.isEmpty() || name.contains("/") || name.contains("..")) continue;
            out.add(new ComputeFileEntry(name, parseLong(p[2], 0L), p[3]));
        }
        return out;
    }

    public static final class FileInspection {
        public final boolean ok;
        public final String kind;
        public final long sizeBytes;
        public final long maxInputBytes;
        public final boolean overQuota;
        public final List<String> csvHeaders;
        public final Map<String, List<String>> sqliteTables;

        public FileInspection(boolean ok, String kind, long sizeBytes, long maxInputBytes, boolean overQuota,
                              List<String> csvHeaders, Map<String, List<String>> sqliteTables) {
            this.ok = ok;
            this.kind = nonNull(kind, "");
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.maxInputBytes = Math.max(0L, maxInputBytes);
            this.overQuota = overQuota;
            this.csvHeaders = csvHeaders == null ? Collections.emptyList() : Collections.unmodifiableList(csvHeaders);
            this.sqliteTables = sqliteTables == null ? Collections.emptyMap() : Collections.unmodifiableMap(sqliteTables);
        }
    }

    public static FileInspection parseFileInspection(String raw) {
        FileInspection failed = new FileInspection(
                false, "", 0, 67108864L, false, Collections.emptyList(), Collections.emptyMap());
        if (raw == null || raw.isEmpty()) {
            return failed;
        }
        int okLines = 0;
        boolean hasFailSignal = false;
        Map<String, String> kv = new LinkedHashMap<>();
        Map<String, List<String>> tables = new LinkedHashMap<>();
        int tableLines = 0;
        for (String line : raw.split("\\r?\\n")) {
            if (line.isEmpty()) continue;
            if (line.startsWith("INSPECT_OK=")) {
                String val = line.substring("INSPECT_OK=".length()).trim();
                if ("1".equals(val)) {
                    okLines++;
                } else {
                    hasFailSignal = true;
                }
                continue;
            }
            if (line.startsWith("INSPECT_ERR=")) {
                hasFailSignal = true;
                continue;
            }
            if (line.startsWith("TABLE=")) {
                String rest = line.substring("TABLE=".length());
                int colIdx = rest.indexOf(':');
                if (colIdx <= 0) {
                    hasFailSignal = true;
                    continue;
                }
                String tbl = rest.substring(0, colIdx).trim();
                if (tbl.isEmpty() || tables.containsKey(tbl)) {
                    hasFailSignal = true;
                    continue;
                }
                List<String> cols = new ArrayList<>();
                String colPart = rest.substring(colIdx + 1);
                if (!colPart.isEmpty()) {
                    for (String c : colPart.split(",")) {
                        String tc = c.trim();
                        if (!tc.isEmpty()) cols.add(tc);
                    }
                }
                tables.put(tbl, Collections.unmodifiableList(cols));
                tableLines++;
                continue;
            }
            int eq = line.indexOf('=');
            if (eq > 0) {
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                if (kv.containsKey(k) && !kv.get(k).equals(v)) {
                    hasFailSignal = true;
                } else {
                    kv.put(k, v);
                }
            }
        }
        if (okLines != 1 || hasFailSignal) {
            return failed;
        }
        String kind = nonNull(kv.get("KIND"), "");
        boolean overQuota = "1".equals(kv.get("OVER_QUOTA"));
        if ("sqlite".equals(kind)) {
            if (overQuota) {
                return failed;
            }
            String tcRaw = kv.get("TABLE_COUNT");
            if (tcRaw != null && !tcRaw.isEmpty()) {
                int declared = parseInt(tcRaw, -1);
                if (declared < 0 || declared != tableLines) {
                    return failed;
                }
            }
            String emptyRaw = kv.get("SQLITE_EMPTY");
            if (emptyRaw != null && !emptyRaw.isEmpty()) {
                if (("1".equals(emptyRaw) && tableLines != 0)
                        || ("0".equals(emptyRaw) && tableLines == 0)
                        || (!"0".equals(emptyRaw) && !"1".equals(emptyRaw))) {
                    return failed;
                }
            }
        }
        List<String> headers = new ArrayList<>();
        String hRaw = kv.get("HEADERS");
        if (hRaw != null && !hRaw.isEmpty()) {
            for (String h : hRaw.split(",")) {
                String t = h.trim();
                if (!t.isEmpty()) headers.add(t);
            }
        }
        return new FileInspection(
                true,
                kind,
                parseLong(kv.get("SIZE_BYTES"), 0L),
                parseLong(kv.get("MAX_INPUT_BYTES"), 67108864L),
                overQuota,
                headers,
                tables
        );
    }

    /**
     * Pure-Java session/request coordinator for async compute-file schema inspection.
     * Ensures stale callbacks, file switches, detail close, and failed inspections never display stale schema.
     */
    public static final class FileInspectTracker {
        private long sessionGen = 0L;
        private long requestSeq = 0L;
        private String currentFile = "";
        private FileInspection current = null;

        public long onSessionBoundary() {
            sessionGen++;
            requestSeq++;
            current = null;
            return sessionGen;
        }

        public void selectFile(String fileName) {
            String next = fileName == null ? "" : fileName.trim();
            if (!next.equals(currentFile)) {
                currentFile = next;
                requestSeq++;
                current = null;
            }
        }

        public long beginInspect(String fileName) {
            currentFile = fileName == null ? "" : fileName.trim();
            current = null;
            return ++requestSeq;
        }

        public long sessionGen() {
            return sessionGen;
        }

        public String currentFile() {
            return currentFile;
        }

        public FileInspection current() {
            return current;
        }

        public boolean acceptResult(long reqSessionGen, long reqSeq, String fileName, boolean ok, String rawPayload) {
            String target = fileName == null ? "" : fileName.trim();
            if (reqSessionGen != sessionGen || reqSeq != requestSeq || !target.equals(currentFile)) {
                return false;
            }
            if (!ok) {
                current = null;
                return true;
            }
            FileInspection parsed = parseFileInspection(rawPayload);
            current = parsed.ok ? parsed : null;
            return true;
        }
    }

    public static final class BackupStatusInfo {
        public static final BackupStatusInfo UNVERIFIED =
                new BackupStatusInfo("", 0, "none", 0L, 0L, false, false);

        public final String storageTarget;
        public final int snapshots;
        public final String latest;
        public final long lastVerifyWall;
        public final long lastRestoreWall;
        public final boolean remoteEnabled;
        public final boolean valid;

        public BackupStatusInfo(String storageTarget, int snapshots, String latest,
                                long lastVerifyWall, long lastRestoreWall, boolean remoteEnabled) {
            this(storageTarget, snapshots, latest, lastVerifyWall, lastRestoreWall, remoteEnabled, true);
        }

        public BackupStatusInfo(String storageTarget, int snapshots, String latest,
                                long lastVerifyWall, long lastRestoreWall, boolean remoteEnabled, boolean valid) {
            this.storageTarget = valid
                    ? nonNull(storageTarget, "phone_local:/sdcard/Workstation/backups/local")
                    : (storageTarget == null ? "" : storageTarget);
            this.snapshots = Math.max(0, snapshots);
            this.latest = nonNull(latest, "none");
            this.lastVerifyWall = Math.max(0L, lastVerifyWall);
            this.lastRestoreWall = Math.max(0L, lastRestoreWall);
            this.remoteEnabled = remoteEnabled;
            this.valid = valid;
        }

        public boolean hasLatestSnapshot() {
            return valid && snapshots > 0 && isValidSnapshotName(latest);
        }
    }

    private static boolean isValidSnapshotName(String name) {
        return name != null
                && name.startsWith("snap_")
                && !name.contains("/")
                && !name.contains("\\")
                && !name.contains("..")
                && name.matches("snap_[A-Za-z0-9_.-]+");
    }

    private static long parseOptionalNonNegLong(String raw) {
        if (raw == null) return 0L;
        String t = raw.trim();
        if (t.isEmpty()) return 0L;
        if (!t.matches("[0-9]+")) return -1L;
        try {
            long v = Long.parseLong(t);
            return v >= 0L ? v : -1L;
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

    public static BackupStatusInfo parseBackupStatus(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return BackupStatusInfo.UNVERIFIED;
        }
        Map<String, String> kv = new LinkedHashMap<>();
        for (String line : raw.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            if ("STORAGE_TARGET".equals(k) || "SNAPSHOTS".equals(k) || "LATEST".equals(k)
                    || "LAST_VERIFY_WALL".equals(k) || "LAST_RESTORE_WALL".equals(k)
                    || "REMOTE_TRANSFER".equals(k)) {
                if (kv.containsKey(k)) {
                    return BackupStatusInfo.UNVERIFIED;
                }
            }
            kv.put(k, v);
        }
        String target = kv.get("STORAGE_TARGET");
        if (target == null || target.isEmpty()) {
            return BackupStatusInfo.UNVERIFIED;
        }

        String snapshotsRaw = kv.get("SNAPSHOTS");
        if (snapshotsRaw == null || !snapshotsRaw.matches("[0-9]+")) {
            return BackupStatusInfo.UNVERIFIED;
        }
        int snapshots;
        try {
            snapshots = Integer.parseInt(snapshotsRaw);
        } catch (NumberFormatException ex) {
            return BackupStatusInfo.UNVERIFIED;
        }
        if (snapshots < 0) {
            return BackupStatusInfo.UNVERIFIED;
        }

        String rem = kv.get("REMOTE_TRANSFER");
        if (!"enabled".equals(rem) && !"disabled_unconfigured".equals(rem)) {
            return BackupStatusInfo.UNVERIFIED;
        }

        long lastVerifyWall = parseOptionalNonNegLong(kv.get("LAST_VERIFY_WALL"));
        long lastRestoreWall = parseOptionalNonNegLong(kv.get("LAST_RESTORE_WALL"));
        if (lastVerifyWall < 0L || lastRestoreWall < 0L) {
            return BackupStatusInfo.UNVERIFIED;
        }

        String latestRaw = kv.get("LATEST");
        String latest;
        if (latestRaw == null || latestRaw.isEmpty() || "none".equals(latestRaw)) {
            latest = "none";
        } else {
            if (snapshots == 0 || !isValidSnapshotName(latestRaw)) {
                return BackupStatusInfo.UNVERIFIED;
            }
            latest = latestRaw;
        }

        return new BackupStatusInfo(
                target,
                snapshots,
                latest,
                lastVerifyWall,
                lastRestoreWall,
                "enabled".equals(rem),
                true
        );
    }

    public static List<TaskItem> parseTaskList(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<TaskItem> list = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            if (!line.startsWith("TASK|")) continue;
            String[] p = line.split("\\|", -1);
            if (p.length < 7) continue;
            list.add(new TaskItem(p[1], p[2], p[3], p[4], p[5], p[6]));
        }
        return list;
    }

    public static final class TaskItem {
        public final String taskId;
        public final String template;
        public final String state;
        public final String reason;
        public final String outFiles;
        public final String error;

        public TaskItem(String taskId, String template, String state, String reason, String outFiles, String error) {
            this.taskId = nonNull(taskId, "");
            this.template = nonNull(template, "");
            this.state = nonNull(state, "");
            this.reason = nonNull(reason, "");
            this.outFiles = nonNull(outFiles, "");
            this.error = nonNull(error, "");
        }

        public boolean canCancel() {
            return canCancelState(state);
        }

        public boolean canRetry() {
            return canRetryState(state);
        }

        public boolean hasResult() {
            return "SUCCEEDED".equals(state) && !outFiles.isEmpty();
        }
    }
}
