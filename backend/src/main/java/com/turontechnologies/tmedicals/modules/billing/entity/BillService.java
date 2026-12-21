package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** What a bill is for. Registration and Consultation bills must be paid in full. */
public enum BillService implements Labelled {
    REGISTRATION("Registration"),
    CONSULTATION("Consultation"),
    PHARMACY("Pharmacy"),
    LABORATORY("Laboratory");

    private final String label;

    BillService(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<BillService> {
        public Db() {
            super(BillService.class);
        }
    }
}
