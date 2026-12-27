package com.turontechnologies.tmedicals.modules.billing.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** {@code BillLine} in domain.ts. {@code amount} is qty × unit, or 0 once a line is struck out. */
@Embeddable
public record BillLine(
        @JsonProperty("desc") @Column(name = "description", nullable = false) String description,
        @Column(nullable = false) int qty,
        @Column(nullable = false) long unit,
        @Column(nullable = false) long amount,
        @Column(name = "drug_id") String drugId,
        @Column(name = "test_id") String testId) {

    public static BillLine of(String description, int qty, long unit) {
        return new BillLine(description, qty, unit, qty * unit, null, null);
    }

    /** A drug line, so the pharmacy can find it again when it re-prices or swaps the drug. */
    public static BillLine drug(String description, int qty, long unit, String drugId) {
        return new BillLine(description, qty, unit, qty * unit, drugId, null);
    }

    /** A lab test line, so the lab can strike it out when the test can't be done. */
    public static BillLine test(String description, long unit, String testId) {
        return new BillLine(description, 1, unit, unit, null, testId);
    }

    public BillLine withQty(int newQty) {
        return new BillLine(description, newQty, unit, newQty * unit, drugId, testId);
    }
}
