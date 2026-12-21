package com.turontechnologies.tmedicals.modules.auth.account;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Whether someone can sign in. Invited people haven't set a password yet. */
public enum AccountStatus implements Labelled {
    ACTIVE("Active"),
    INVITED("Invited"),
    DISABLED("Disabled");

    private final String label;

    AccountStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<AccountStatus> {
        public Db() {
            super(AccountStatus.class);
        }
    }
}
