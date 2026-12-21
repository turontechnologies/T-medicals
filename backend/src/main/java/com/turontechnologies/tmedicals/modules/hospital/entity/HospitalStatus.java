package com.turontechnologies.tmedicals.modules.hospital.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Pending until first activated. Staff can sign in only while Active. */
public enum HospitalStatus implements Labelled {
    PENDING("Pending"),
    ACTIVE("Active"),
    SUSPENDED("Suspended");

    private final String label;

    HospitalStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<HospitalStatus> {
        public Db() {
            super(HospitalStatus.class);
        }
    }
}
