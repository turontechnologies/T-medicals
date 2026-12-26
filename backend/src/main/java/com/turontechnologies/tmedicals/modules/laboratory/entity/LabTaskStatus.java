package com.turontechnologies.tmedicals.modules.laboratory.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** {@code labStatus} in core.ts. Stored for list filters, recomputed by {@link LabTask#refresh()}. */
public enum LabTaskStatus implements Labelled {
    PENDING("Pending"),
    PROCESSING("Processing"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    private final String label;

    LabTaskStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<LabTaskStatus> {
        public Db() {
            super(LabTaskStatus.class);
        }
    }
}
