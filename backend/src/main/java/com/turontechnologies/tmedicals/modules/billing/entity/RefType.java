package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** The record a bill pays for. */
public enum RefType implements Labelled {
    PATIENT("patient"),
    CONSULTATION("consultation"),
    PHARMACY("pharmacy"),
    LAB("lab");

    private final String label;

    RefType(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<RefType> {
        public Db() {
            super(RefType.class);
        }
    }
}
