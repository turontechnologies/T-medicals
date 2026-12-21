package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** A Paystack checkout, until Paystack confirms it. */
public enum OnlinePaymentStatus implements Labelled {
    PENDING("Pending"),
    SUCCESSFUL("Successful"),
    FAILED("Failed");

    private final String label;

    OnlinePaymentStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<OnlinePaymentStatus> {
        public Db() {
            super(OnlinePaymentStatus.class);
        }
    }
}
