package com.turontechnologies.tmedicals.security;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Platform areas. A platform role holds a level 0-3 on each (business-rules.md, section 3). */
public enum PlatformArea implements Labelled {
    DASHBOARD("dashboard"),
    HOSPITALS("hospitals"),
    PATIENTS("patients"),
    FINANCE("finance"),
    SETTINGS("settings");

    private final String label;

    PlatformArea(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<PlatformArea> {
        public Db() {
            super(PlatformArea.class);
        }
    }
}
