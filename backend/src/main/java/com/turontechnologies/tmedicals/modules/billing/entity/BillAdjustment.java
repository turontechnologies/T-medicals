package com.turontechnologies.tmedicals.modules.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;

/** A change to a line after the bill was raised, with who made it and why. */
@Embeddable
public record BillAdjustment(
        @Column(nullable = false) Instant at,
        @Column(name = "by_id", nullable = false) String byId,
        @Column(name = "by_name", nullable = false) String byName,
        @Column(name = "by_role", nullable = false) String byRole,
        @Column(nullable = false) String line,
        @Column(name = "from_amount") Long fromAmount,
        @Column(name = "to_amount", nullable = false) long toAmount,
        @Column(nullable = false) String reason) {}
