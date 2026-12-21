package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** A refund request waits for a finance manager. */
public enum RefundStatus implements Labelled {
    REQUESTED("Requested"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    private final String label;

    RefundStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<RefundStatus> {
        public Db() {
            super(RefundStatus.class);
        }
    }
}
