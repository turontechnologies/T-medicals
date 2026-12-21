package com.turontechnologies.tmedicals.modules.staff.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Where someone works. Used by the roster and its cover warnings. */
public enum Department implements Labelled {
    ADMINISTRATION("Administration"),
    RECEPTION("Counter / Reception"),
    CONSULTATION("Consultation"),
    PHARMACY("Pharmacy"),
    LABORATORY("Laboratory"),
    FINANCE("Finance");

    private final String label;

    Department(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<Department> {
        public Db() {
            super(Department.class);
        }
    }
}
