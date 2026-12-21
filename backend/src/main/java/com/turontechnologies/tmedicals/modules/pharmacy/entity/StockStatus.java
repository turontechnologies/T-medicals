package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.turontechnologies.tmedicals.common.persistence.Labelled;
import java.time.LocalDate;

/** {@code stockStatus} in core.ts: the first rule that matches wins. Never stored. */
public enum StockStatus implements Labelled {
    EXPIRED("Expired"),
    OUT_OF_STOCK("Out of stock"),
    LOW_STOCK("Low stock"),
    EXPIRING_SOON("Expiring soon"),
    IN_STOCK("In stock");

    /** "Expiring soon" means the expiry date is at most this many days away. */
    public static final int EXPIRING_DAYS = 90;

    private final String label;

    StockStatus(String label) {
        this.label = label;
    }

    @Override
    @JsonValue
    public String label() {
        return label;
    }

    public static StockStatus of(int qty, int reorder, LocalDate expiry, LocalDate today) {
        if (expiry.isBefore(today)) return EXPIRED;
        if (qty <= 0) return OUT_OF_STOCK;
        if (qty <= reorder) return LOW_STOCK;
        if (!expiry.isAfter(today.plusDays(EXPIRING_DAYS))) return EXPIRING_SOON;
        return IN_STOCK;
    }
}
