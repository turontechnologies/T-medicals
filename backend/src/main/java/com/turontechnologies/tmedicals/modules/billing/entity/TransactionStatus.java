package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Failed transactions are kept for the record but move no money. */
public enum TransactionStatus implements Labelled {
    SUCCESSFUL("Successful"),
    FAILED("Failed");

    private final String label;

    TransactionStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<TransactionStatus> {
        public Db() {
            super(TransactionStatus.class);
        }
    }
}
