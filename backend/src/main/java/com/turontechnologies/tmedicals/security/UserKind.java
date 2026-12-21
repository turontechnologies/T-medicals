package com.turontechnologies.tmedicals.security;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Hospital staff, or a T-Medical (platform) admin. */
public enum UserKind implements Labelled {
    STAFF("staff"),
    SUPER("super");

    private final String label;

    UserKind(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<UserKind> {
        public Db() {
            super(UserKind.class);
        }
    }
}
