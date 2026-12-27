package com.op12.workstation.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class ServiceGuide {
    public enum ActionType {
        OPEN_APP,
        OPEN_URL,
        COPY_TEXT,
        ROOT_ACTION
    }

    public static final class EntryAction {
        public final String label;
        public final ActionType type;
        public final String target;
        public final boolean accent;

        public EntryAction(String label, ActionType type, String target, boolean accent) {
            this.label = Objects.requireNonNull(label, "label");
            this.type = Objects.requireNonNull(type, "type");
            this.target = Objects.requireNonNull(target, "target");
            this.accent = accent;
        }
    }

    public final String serviceId;
    public final String title;
    public final String whatItIs;
    public final String whenToUse;
    public final List<String> quickStartSteps;
    public final List<EntryAction> entryActions;
    public final List<EntryAction> presetCommands;
    public final boolean supportsCustomDebian;

    public ServiceGuide(
            String serviceId,
            String title,
            String whatItIs,
            String whenToUse,
            List<String> quickStartSteps,
            List<EntryAction> entryActions,
            List<EntryAction> presetCommands,
            boolean supportsCustomDebian
    ) {
        this.serviceId = Objects.requireNonNull(serviceId, "serviceId");
        this.title = Objects.requireNonNull(title, "title");
        this.whatItIs = Objects.requireNonNull(whatItIs, "whatItIs");
        this.whenToUse = Objects.requireNonNull(whenToUse, "whenToUse");
        this.quickStartSteps = quickStartSteps == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(quickStartSteps);
        this.entryActions = entryActions == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(entryActions);
        this.presetCommands = presetCommands == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(presetCommands);
        this.supportsCustomDebian = supportsCustomDebian;
    }
}
