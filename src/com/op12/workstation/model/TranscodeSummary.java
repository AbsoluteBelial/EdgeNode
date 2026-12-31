package com.op12.workstation.model;

import static com.op12.workstation.model.ModelParse.canCancelState;
import static com.op12.workstation.model.ModelParse.canRetryState;
import static com.op12.workstation.model.ModelParse.decodeB64;
import static com.op12.workstation.model.ModelParse.nonNull;
import static com.op12.workstation.model.ModelParse.parseInt;
import static com.op12.workstation.model.ModelParse.parseLong;

import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TranscodeSummary {
    public static final TranscodeSummary ABSENT = new TranscodeSummary(
            false, false, 0, 0, 0, 0, 0, 0, 0, "", "IDLE", -1, -1, "", "", -1);

    public static final class TranscodeJob {
        public final String jobId;
        public final String batchId;
        public final String state;
        public final String reason;
        public final String inputName;
        public final String outputName;
        public final String codec;
        public final String bitrate;
        public final String scale;
        public final int attempts;
        public final int progressPct;
        public final int etaSec;
        public final int elapsedSec;
        public final String speed;
        public final double peakTempC;
        public final String error;

        public TranscodeJob(
                String jobId, String batchId, String state, String reason,
                String inputName, String outputName, String codec, String bitrate, String scale,
                int attempts, int progressPct, int etaSec, int elapsedSec,
                String speed, double peakTempC, String error
        ) {
            this.jobId = nonNull(jobId, "");
            this.batchId = nonNull(batchId, "");
            this.state = nonNull(state, "UNKNOWN");
            this.reason = nonNull(reason, "");
            this.inputName = nonNull(inputName, "");
            this.outputName = nonNull(outputName, "");
            this.codec = nonNull(codec, "hevc");
            this.bitrate = nonNull(bitrate, "8M");
            this.scale = nonNull(scale, "1080p");
            this.attempts = Math.max(0, attempts);
            this.progressPct = progressPct;
            this.etaSec = etaSec;
            this.elapsedSec = Math.max(0, elapsedSec);
            this.speed = nonNull(speed, "");
            this.peakTempC = peakTempC;
            this.error = nonNull(error, "");
        }

        public boolean canCancel() {
            return canCancelState(state);
        }

        public boolean canRetry() {
            return canRetryState(state);
        }
    }

    public static final class JobPage {
        public final int total;
        public final int offset;
        public final int limit;
        public final int nextOffset;
        public final boolean truncated;
        public final boolean complete;
        public final List<TranscodeJob> jobs;

        public JobPage(int total, int offset, int limit, List<TranscodeJob> jobs) {
            this(total, offset, limit, offset + (jobs == null ? 0 : jobs.size()), false, true, jobs);
        }

        public JobPage(int total, int offset, int limit, int nextOffset, boolean truncated, boolean complete, List<TranscodeJob> jobs) {
            this.total = Math.max(0, total);
            this.offset = Math.max(0, offset);
            this.limit = Math.max(1, limit);
            this.nextOffset = Math.max(this.offset, nextOffset);
            this.truncated = truncated;
            this.complete = complete;
            this.jobs = jobs == null ? Collections.emptyList() : Collections.unmodifiableList(jobs);
        }

        public boolean hasMore() {
            return truncated || nextOffset < total;
        }
    }

    public static final class InputMedia {
        public final String name;
        public final long sizeBytes;

        public InputMedia(String name, long sizeBytes) {
            this.name = nonNull(name, "");
            this.sizeBytes = Math.max(0L, sizeBytes);
        }

        public String sizeLabel() {
            if (sizeBytes >= 1024L * 1024L) {
                return String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0));
            }
            if (sizeBytes >= 1024L) {
                return String.format(Locale.US, "%.0f KB", sizeBytes / 1024.0);
            }
            return sizeBytes + " B";
        }
    }

    public final boolean capable;
    public final boolean workerAlive;
    public final int queued;
    public final int waiting;
    public final int running;
    public final int failed;
    public final int interrupted;
    public final int done;
    public final int cancelled;
    public final String activeJobId;
    public final String activeState;
    public final int activePct;
    public final int activeEtaSec;
    public final String activeReason;
    public final String activeCodec;
    public final int ageSec;

    public TranscodeSummary(
            boolean capable, boolean workerAlive, int queued, int waiting, int running,
            int failed, int interrupted, int done, int cancelled,
            String activeJobId, String activeState, int activePct, int activeEtaSec,
            String activeReason, String activeCodec, int ageSec
    ) {
        this.capable = capable;
        this.workerAlive = workerAlive;
        this.queued = Math.max(0, queued);
        this.waiting = Math.max(0, waiting);
        this.running = Math.max(0, running);
        this.failed = Math.max(0, failed);
        this.interrupted = Math.max(0, interrupted);
        this.done = Math.max(0, done);
        this.cancelled = Math.max(0, cancelled);
        this.activeJobId = nonNull(activeJobId, "");
        this.activeState = nonNull(activeState, "IDLE");
        this.activePct = activePct;
        this.activeEtaSec = activeEtaSec;
        this.activeReason = nonNull(activeReason, "");
        this.activeCodec = nonNull(activeCodec, "");
        this.ageSec = ageSec;
    }

    public static TranscodeSummary parse(Map<String, String> kv) {
        if (kv == null || kv.isEmpty()) return ABSENT;
        boolean hasCap = "1".equals(kv.get("TCQ_CAP")) || kv.containsKey("TCQ_SCHEMA");
        if (!hasCap) return ABSENT;
        return new TranscodeSummary(
                true,
                "1".equals(kv.get("TCQ_WORKER")),
                parseInt(kv.get("TCQ_QUEUED"), 0),
                parseInt(kv.get("TCQ_WAITING"), 0),
                parseInt(kv.get("TCQ_RUNNING"), 0),
                parseInt(kv.get("TCQ_FAILED"), 0),
                parseInt(kv.get("TCQ_INTERRUPTED"), 0),
                parseInt(kv.get("TCQ_DONE"), 0),
                parseInt(kv.get("TCQ_CANCELLED"), 0),
                kv.getOrDefault("TCQ_ACTIVE_ID", ""),
                kv.getOrDefault("TCQ_ACTIVE_STATE", "IDLE"),
                parseInt(kv.get("TCQ_ACTIVE_PCT"), -1),
                parseInt(kv.get("TCQ_ACTIVE_ETA"), -1),
                kv.getOrDefault("TCQ_ACTIVE_REASON", ""),
                kv.getOrDefault("TCQ_ACTIVE_CODEC", ""),
                parseInt(kv.get("TCQ_AGE"), -1)
        );
    }

    public static JobPage parseJobList(String raw) {
        if (raw == null || raw.isEmpty()) return new JobPage(0, 0, 20, 0, false, false, Collections.emptyList());
        int total = 0, offset = 0, limit = 20, nextOffset = -1;
        boolean sawHeader = false, truncated = false, sawEnd = false;
        List<TranscodeJob> list = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            String t = line.trim();
            if (t.startsWith("TOTAL=")) {
                sawHeader = true;
                for (String tok : t.split("\\s+")) {
                    if (tok.startsWith("TOTAL=")) total = parseInt(tok.substring(6), 0);
                    else if (tok.startsWith("OFFSET=")) offset = parseInt(tok.substring(7), 0);
                    else if (tok.startsWith("LIMIT=")) limit = parseInt(tok.substring(6), 20);
                }
            } else if ("TRUNCATED=1".equals(t)) {
                truncated = true;
            } else if ("TRUNCATED=0".equals(t)) {
                truncated = false;
            } else if (t.startsWith("NEXT_OFFSET=")) {
                nextOffset = parseInt(t.substring(12), -1);
            } else if ("END=1".equals(t)) {
                sawEnd = true;
            } else if (t.startsWith("JOB|")) {
                String[] p = t.split("\\|", -1);
                if (p.length >= 17) {
                    list.add(new TranscodeJob(
                            p[1], p[2], p[3], p[4],
                            decodeB64(p[5]), decodeB64(p[6]),
                            p[7], p[8], p[9],
                            parseInt(p[10], 0),
                            parseInt(p[11], -1),
                            parseInt(p[12], -1),
                            parseInt(p[13], 0),
                            p[14],
                            parseInt(p[15], 0) / 1000.0,
                            p[16]
                    ));
                }
            }
        }
        int resolvedNext = nextOffset >= 0 ? nextOffset : (offset + list.size());
        // Compatibility: accept v4.5.0 payloads without TRUNCATED/END only when all expected rows arrived;
        // any v4.5.2 payload (or short page cut off before TRUNCATED=) requires END=1.
        boolean hasV452Markers = raw.contains("TRUNCATED=") || raw.contains("NEXT_OFFSET=") || raw.contains("END=");
        int expectedOnPage = Math.min(Math.max(1, limit), Math.max(0, total - Math.max(0, offset)));
        boolean complete = sawHeader && (sawEnd || (!hasV452Markers && list.size() >= expectedOnPage));
        return new JobPage(total, offset, limit, resolvedNext, truncated, complete, list);
    }

    public static String buildRequestSignature(List<String> files, String codec, String bitrate, String scale, boolean allowSw) {
        StringBuilder sb = new StringBuilder();
        sb.append(nonNull(codec, "")).append('|')
                .append(nonNull(bitrate, "")).append('|')
                .append(nonNull(scale, "")).append('|')
                .append(allowSw ? '1' : '0');
        if (files != null) {
            for (String f : files) {
                sb.append('|').append(nonNull(f, ""));
            }
        }
        return sb.toString();
    }

    public static List<InputMedia> parseInputs(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<InputMedia> out = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            String t = line.trim();
            int bar = t.indexOf('|');
            if (bar <= 0) continue;
            String name = decodeB64(t.substring(0, bar));
            long sz = parseLong(t.substring(bar + 1), 0L);
            if (!name.isEmpty()) out.add(new InputMedia(name, sz));
        }
        return Collections.unmodifiableList(out);
    }

    public static String stateLabel(String state) {
        return switch (nonNull(state, "")) {
            case "QUEUED" -> I18n.t("排队中", "Queued");
            case "WAITING" -> I18n.t("等待条件", "Waiting");
            case "RUNNING" -> I18n.t("转码中", "Encoding");
            case "CANCELLING" -> I18n.t("正在取消", "Cancelling");
            case "CANCELLED" -> I18n.t("已取消", "Cancelled");
            case "SUCCEEDED" -> I18n.t("已完成", "Succeeded");
            case "FAILED" -> I18n.t("失败", "Failed");
            case "INTERRUPTED" -> I18n.t("已中断", "Interrupted");
            default -> I18n.t("空闲", "Idle");
        };
    }

    public static String reasonLabel(String reason) {
        String r = nonNull(reason, "");
        if (r.startsWith("duration_mismatch")) {
            return I18n.t("成片时长与输入严重不符，已拒发", "Output duration mismatch; publish blocked");
        }
        if (r.startsWith("dimension_mismatch")) {
            return I18n.t("成片分辨率不符合缩放要求，已拒发", "Output dimensions mismatch; publish blocked");
        }
        if (r.startsWith("codec_mismatch")) {
            return I18n.t("成片编码格式不符，已拒发", "Output codec mismatch; publish blocked");
        }
        return switch (r) {
            case "thermal_throttled" -> I18n.t("机身温控限频生效，暂停派发", "Paused: thermal throttle active");
            case "low_disk_space" -> I18n.t("剩余存储空间不足，暂停派发", "Paused: low disk space");
            case "low_battery" -> I18n.t("低电量放电中，暂停派发", "Paused: low battery discharging");
            case "perf_locked_powersave" -> I18n.t("手动节能锁生效，暂缓派发", "Deferred: powersave lock active");
            case "pc_transcode_busy" -> I18n.t("PC 转码租约占用中，延后派发", "Deferred: PC transcode lease active");
            case "before_first_unlock" -> I18n.t("等待开机首次解锁", "Waiting for first unlock");
            case "device_rebooted" -> I18n.t("整机重启中断，需手动确认重试", "Interrupted by reboot; tap Retry");
            case "worker_lost", "worker_lost_before_pid" -> I18n.t("执行器异常退出，需手动确认重试", "Worker exited; tap Retry");
            case "publish_conflict" -> I18n.t("目标文件名冲突（临时成片已保留）", "Output conflict (temp preserved)");
            case "publish_hash_mismatch" -> I18n.t("发布文件摘要不符，需人工复核", "Published file digest mismatch");
            case "input_changed" -> I18n.t("排队后源文件已变化，请重新选择", "Input changed since enqueue; re-select");
            case "tail_decode_failed" -> I18n.t("成片尾部解码校验失败，已拒发", "Output tail decode failed; blocked");
            case "user_cancelled" -> I18n.t("用户主动取消", "Cancelled by user");
            case "completed", "reconciled_published" -> I18n.t("输出校验通过并安全发布", "Verified & published");
            case "completed_unknown_in_dur" -> I18n.t("输入时长未知，抽样解码通过并发布", "Unknown input duration; sample-verified & published");
            case "encoding" -> I18n.t("Termux UID 硬件编码运行中", "Hardware encoding (Termux UID)");
            case "queued", "user_retry" -> I18n.t("等待单执行器领取", "Awaiting worker claim");
            default -> r;
        };
    }
}
