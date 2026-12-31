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

    public AlertItem(Severity severity, String code, String title, String detail, String serviceId) {
        this.severity = Objects.requireNonNull(severity, "severity");
        this.code = Objects.requireNonNull(code, "code");
        this.title = Objects.requireNonNull(title, "title");
        this.detail = Objects.requireNonNull(detail, "detail");
        this.serviceId = serviceId == null ? "" : serviceId;
    }
}
