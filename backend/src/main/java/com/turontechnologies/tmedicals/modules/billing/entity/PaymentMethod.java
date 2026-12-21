package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** How money was received or paid back. */
public enum PaymentMethod implements Labelled {
    ONLINE("Online"),
    CASH("Cash"),
    BANK_TRANSFER("Bank transfer"),
    POS("POS");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<PaymentMethod> {
        public Db() {
            super(PaymentMethod.class);
        }
    }
}
