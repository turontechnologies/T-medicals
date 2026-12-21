package com.turontechnologies.tmedicals.modules.staff.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Employment status. Suspending someone also disables their account. */
public enum StaffStatus implements Labelled {
    ACTIVE("Active"),
    SUSPENDED("Suspended");

    private final String label;

    StaffStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<StaffStatus> {
        public Db() {
            super(StaffStatus.class);
        }
    }
}
