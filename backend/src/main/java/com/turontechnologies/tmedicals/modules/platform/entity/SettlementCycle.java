package com.turontechnologies.tmedicals.modules.platform.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** How often commission is settled with hospitals. */
public enum SettlementCycle implements Labelled {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly");

    private final String label;

    SettlementCycle(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<SettlementCycle> {
        public Db() {
            super(SettlementCycle.class);
        }
    }
}
