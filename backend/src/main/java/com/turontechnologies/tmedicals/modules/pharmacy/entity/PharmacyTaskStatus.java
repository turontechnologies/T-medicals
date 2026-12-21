package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** {@code pharmStatus} in core.ts. Stored for list filters, recomputed by {@link PharmacyTask#refresh()}. */
public enum PharmacyTaskStatus implements Labelled {
    PENDING("Pending"),
    PROCESSING("Processing"),
    PARTIALLY_FULFILLED("Partially Fulfilled"),
    COMPLETED("Completed"),
    AWAITING_DOCTOR("Awaiting doctor"),
    CANCELLED("Cancelled");

    private final String label;

    PharmacyTaskStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<PharmacyTaskStatus> {
        public Db() {
            super(PharmacyTaskStatus.class);
        }
    }
}
