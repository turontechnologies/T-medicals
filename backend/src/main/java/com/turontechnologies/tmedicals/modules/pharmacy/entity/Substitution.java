package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;

/** A pharmacist's request to give another drug, waiting for or answered by the prescribing doctor. */
public record Substitution(
        String drugId, String name, String reason, String status, ActorRef by, Instant at, ActorRef decidedBy,
        Instant decidedAt) {

    public static final String PENDING = "Pending";
    public static final String APPROVED = "Approved";
    public static final String REJECTED = "Rejected";

    public boolean pending() {
        return PENDING.equals(status);
    }

    public Substitution decided(boolean approve, ActorRef by, Instant at) {
        return new Substitution(drugId, name, reason, approve ? APPROVED : REJECTED, this.by, this.at, by, at);
    }
}
