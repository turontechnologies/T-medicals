package com.turontechnologies.tmedicals.modules.laboratory.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;

/**
 * {@code LabResult} in domain.ts. An earlier result that was corrected also carries
 * {@code replacedAt}, {@code replacedBy} and {@code reason}; a current one leaves them null.
 */
public record LabResult(
        String value, String flag, String comment, LabFileRef file, ActorRef by, Instant at,
        Instant replacedAt, ActorRef replacedBy, String reason) {

    public static LabResult of(String value, String flag, String comment, LabFileRef file, ActorRef by, Instant at) {
        return new LabResult(value, flag, comment, file, by, at, null, null, null);
    }

    public LabResult replaced(Instant at, ActorRef by, String why) {
        return new LabResult(value, flag, comment, file, this.by, this.at, at, by, why);
    }
}
