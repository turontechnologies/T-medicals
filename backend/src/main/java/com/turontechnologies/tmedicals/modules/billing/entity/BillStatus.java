package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Derived from a bill's amounts, never stored (business-rules.md section 4). */
public enum BillStatus implements Labelled {
    CANCELLED("Cancelled"),
    REFUNDED("Refunded"),
    FULLY_PAID("Fully Paid"),
    PARTIALLY_PAID("Partially Paid"),
    FAILED("Failed"),
    UNPAID("Unpaid");

    private final String label;

    BillStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<BillStatus> {
        public Db() {
            super(BillStatus.class);
        }
    }
}
