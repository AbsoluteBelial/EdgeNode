package com.op12.workstation.model;

import com.op12.workstation.util.I18n;
import java.util.Objects;

public final class ServiceItem {
    public enum Group {
        RUNTIME("核心运行时", "CORE RUNTIME"),
        PIPELINE("数据与媒体管线", "DATA & MEDIA PIPELINES"),
        GOVERNANCE("系统治理与预留", "SYSTEM GOVERNANCE");

        private final String zh;
        private final String en;

        Group(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }

        public String title() {
            return I18n.t(zh, en);
        }
    }

    public enum State {
        RUNNING,
        ACTIVE,
        IDLE,
        DEFERRED,
        STOPPED,
        ALERT
    }

    public final String id;
    public final Group group;
    public final String name;
    public final String statusLabel;
    public final State state;
    public final String summary;
    public final String detail;
    public final String actionKey;
    public final String actionLabel;

    public ServiceItem(
            String id,
            Group group,
            String name,
            String statusLabel,
            State state,
            String summary,
            String detail,
            String actionKey,
            String actionLabel
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.group = Objects.requireNonNull(group, "group");
        this.name = Objects.requireNonNull(name, "name");
        this.statusLabel = Objects.requireNonNull(statusLabel, "statusLabel");
        this.state = Objects.requireNonNull(state, "state");
        this.summary = Objects.requireNonNull(summary, "summary");
        this.detail = Objects.requireNonNull(detail, "detail");
        this.actionKey = actionKey == null ? "" : actionKey;
        this.actionLabel = actionLabel == null ? "" : actionLabel;
    }

    public boolean hasQuickAction() {
        return !actionKey.isEmpty() && !actionLabel.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ServiceItem other)) return false;
        return Objects.equals(id, other.id)
                && group == other.group
                && state == other.state
                && Objects.equals(name, other.name)
                && Objects.equals(statusLabel, other.statusLabel)
                && Objects.equals(summary, other.summary)
                && Objects.equals(actionKey, other.actionKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, group, state, name, statusLabel, summary, actionKey);
    }

    @Override
    public String toString() {
        return name + " [" + statusLabel + "]";
    }
}
