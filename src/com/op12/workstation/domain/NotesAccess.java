package com.op12.workstation.domain;

import com.op12.workstation.model.DebianTaskSummary.TaskItem;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** UI-thread guard. Local invalidation must precede the asynchronous clear request. */
public final class NotesAccess {
    public enum ProbeState {
        UNCHECKED, UNSUPPORTED, PENDING_CLEAR, CLEARING, READY
    }

    private long generation;
    private long epoch = -1;
    private boolean checked;
    private boolean supported;
    private boolean clearing;
    private boolean pending;

    public static boolean isNotes(String template) {
        return "notes_query".equals(template) || "notes_index".equals(template);
    }

    // The ordinary request signature contains the scope path and the full search term.
    public String pendingSignature(String template, String raw) {
        if (!isNotes(template)) return raw;
        String safeRaw = raw == null ? "" : raw;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(safeRaw.getBytes(StandardCharsets.UTF_8));
            return template + "|" + epoch + "|" + Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean revoked(TaskItem task) {
        return task != null && ("CLEARED".equals(task.state) || "notes_cleared".equals(task.reason));
    }

    public boolean permits(TaskItem task) {
        return task != null && (!isNotes(task.template) || (canUse() && !revoked(task)));
    }

    public long generation() { return generation; }
    public boolean isCurrent(long token) { return token == generation && !clearing; }
    public boolean canClear() { return supported && !clearing; }
    public boolean canUse() { return canClear() && !pending; }
    public boolean isClearing() { return clearing; }

    public ProbeState probeState() {
        if (clearing) return ProbeState.CLEARING;
        if (supported) return pending ? ProbeState.PENDING_CLEAR : ProbeState.READY;
        return checked ? ProbeState.UNSUPPORTED : ProbeState.UNCHECKED;
    }

    public boolean isUnchecked() {
        return probeState() == ProbeState.UNCHECKED;
    }

    public void invalidate() {
        generation++;
        supported = false;
        checked = false;
    }

    public void updateList(String raw) {
        if (clearing) return;
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            invalidate();
            return;
        }
        String[] lines = trimmed.split("\\r?\\n");
        boolean complete = "END=1".equals(lines[lines.length - 1]);
        String status = field(lines, "NOTES_CLEAR_PENDING=");
        long remote = parseEpoch(field(lines, "CLEAR_EPOCH="));
        if (!complete || !"2".equals(field(lines, "NOTES_CLEAR_V="))
                || remote < 0 || remote < epoch || !("0".equals(status) || "1".equals(status))) {
            invalidate();
            // Only mark UNSUPPORTED when a complete legacy/malformed protocol reply arrived;
            // empty or truncated failures stay UNCHECKED rather than claiming legacy backend.
            checked = complete;
            return;
        }
        boolean incomplete = "1".equals(status);
        if (remote != epoch || pending != incomplete) generation++;
        epoch = remote;
        checked = true;
        supported = true;
        pending = incomplete;
    }

    public boolean beginClear() {
        if (!canClear()) return false;
        generation++;
        clearing = true;
        return true;
    }

    public boolean finishClear(boolean ok, String message) {
        if (!clearing) return false;
        clearing = false;
        String ack = message == null ? "" : message.trim();
        String prefix = "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=";
        long next = ack.startsWith(prefix) ? parseEpoch(ack.substring(prefix.length())) : -1;
        pending = !ok || next <= epoch;
        if (!pending) epoch = next;
        return !pending;
    }

    private static String field(String[] lines, String prefix) {
        String value = null;
        for (String line : lines) {
            if (!line.startsWith(prefix)) continue;
            if (value != null) return "";
            value = line.substring(prefix.length());
        }
        return value;
    }

    private static long parseEpoch(String value) {
        if (value == null || !value.matches("[0-9]+")) return -1;
        try { return Long.parseLong(value); }
        catch (NumberFormatException e) { return -1; }
    }
}
