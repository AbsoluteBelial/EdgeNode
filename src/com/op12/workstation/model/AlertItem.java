package com.op12.workstation.model;

import java.util.Objects;

public final class AlertItem {
    public enum Severity {
        CRITICAL,
        WARNING
    }

    public final Severity severity;
    public final String code;
    public final String title;
    public final String detail;
    public final String serviceId;

    public AlertItem(Severity severity, String code, String title, String detail) {
        this(severity, code, title, detail, "");
    }

    public AlertItem(Severity severity, String code, String title, String detail, String serviceId) {
        this.severity = Objects.requireNonNull(severity, "severity");
        this.code = Objects.requireNonNull(code, "code");
        this.title = Objects.requireNonNull(title, "title");
        this.detail = Objects.requireNonNull(detail, "detail");
        this.serviceId = serviceId == null ? "" : serviceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AlertItem other)) return false;
        return severity == other.severity && Objects.equals(code, other.code)
                && Objects.equals(title, other.title) && Objects.equals(detail, other.detail);
    }

    @Override
    public int hashCode() {
        return Objects.hash(severity, code, title, detail);
    }

    @Override
    public String toString() {
        return "[" + severity + "] " + code + ": " + title;
    }
}
