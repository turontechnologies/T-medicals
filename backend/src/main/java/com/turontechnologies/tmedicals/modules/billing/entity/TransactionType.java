package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Money in, or money back to the patient. */
public enum TransactionType implements Labelled {
    PAYMENT("Payment"),
    REFUND("Refund");

    private final String label;

    TransactionType(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<TransactionType> {
        public Db() {
            super(TransactionType.class);
        }
    }
}
