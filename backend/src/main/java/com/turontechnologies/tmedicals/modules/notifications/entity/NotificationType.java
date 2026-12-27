package com.turontechnologies.tmedicals.modules.notifications.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.LabelConverter;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import jakarta.persistence.Converter;

/** Drives the notification's icon and the filter (contract §14). */
public enum NotificationType implements Labelled {
    CONSULT("consult"),
    PHARMACY("pharmacy"),
    LAB("lab"),
    BILL("bill"),
    ROSTER("roster"),
    OTHER("other");

    private final String label;

    NotificationType(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    @Converter(autoApply = true)
    public static class Db extends LabelConverter<NotificationType> {
        public Db() {
            super(NotificationType.class);
        }
    }
}
