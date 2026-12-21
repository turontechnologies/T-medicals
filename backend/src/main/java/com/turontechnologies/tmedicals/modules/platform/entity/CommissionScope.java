package com.turontechnologies.tmedicals.modules.platform.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Which hospital payments T-Medical takes commission on. */
public enum CommissionScope implements Labelled {
    ALL("All hospital payments"),
    ONLINE_ONLY("Online payments only");

    private final String label;

    CommissionScope(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<CommissionScope> {
        public Db() {
            super(CommissionScope.class);
        }
    }
}
