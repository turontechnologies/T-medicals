package com.turontechnologies.tmedicals.modules.consultations.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;
import java.util.Set;

/** Awaiting payment → Waiting → In progress → Completed. Cancelled when its bill is cancelled first. */
public enum ConsultationStatus implements Labelled {
    AWAITING_PAYMENT("Awaiting payment"),
    WAITING("Waiting"),
    IN_PROGRESS("In progress"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    /** A patient may have only one of these at a time. */
    public static final Set<ConsultationStatus> OPEN = Set.of(AWAITING_PAYMENT, WAITING, IN_PROGRESS);

    private final String label;

    ConsultationStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<ConsultationStatus> {
        public Db() {
            super(ConsultationStatus.class);
        }
    }
}
