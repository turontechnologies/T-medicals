package com.turontechnologies.tmedicals.modules.auth.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** What an emailed link is for. */
public enum TokenPurpose implements Labelled {
    INVITE("invite"),
    RESET("reset");

    private final String label;

    TokenPurpose(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<TokenPurpose> {
        public Db() {
            super(TokenPurpose.class);
        }
    }
}
