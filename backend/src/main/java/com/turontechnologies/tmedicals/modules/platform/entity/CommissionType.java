package com.turontechnologies.tmedicals.modules.platform.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** A share of each payment, or a flat fee per payment. */
public enum CommissionType implements Labelled {
    PERCENT("percent"),
    FIXED("fixed");

    private final String label;

    CommissionType(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<CommissionType> {
        public Db() {
            super(CommissionType.class);
        }
    }
}
