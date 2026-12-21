package com.turontechnologies.tmedicals.security;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Hospital modules. A role holds a level 0-3 on each (business-rules.md, section 2). */
public enum Module implements Labelled {
    PATIENTS("patients"),
    CONSULTATION("consultation"),
    PHARMACY("pharmacy"),
    LABORATORY("laboratory"),
    FINANCE("finance"),
    STAFF("staff"),
    ROSTER("roster"),
    SETTINGS("settings");

    private final String label;

    Module(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<Module> {
        public Db() {
            super(Module.class);
        }
    }
}
