package com.turontechnologies.tmedicals.modules.patients.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Pending payment until the registration fee is fully paid. */
public enum PatientStatus implements Labelled {
    PENDING_PAYMENT("Pending payment"),
    ACTIVE("Active"),
    SUSPENDED("Suspended");

    private final String label;

    PatientStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<PatientStatus> {
        public Db() {
            super(PatientStatus.class);
        }
    }
}
