package com.turontechnologies.tmedicals.modules.laboratory.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code LabTestOrder} in domain.ts: one test on a lab request, with its price at the time it was
 * ordered. {@code status} is Pending, Done or Cancelled.
 */
public record LabTestOrder(
        String testId, String name, long price, String unit, String range, String status, LabResult result,
        List<LabResult> previous, Cancellation cancelled) {

    public static final String PENDING = "Pending";
    public static final String DONE = "Done";
    public static final String CANCELLED = "Cancelled";

    /** Why a test couldn't be done, and whether the money went back ({@code refund}) or on account ({@code credit}). */
    public record Cancellation(ActorRef by, Instant at, String reason, String resolution) {}

    public static LabTestOrder ordered(String testId, String name, long price, String unit, String range) {
        return new LabTestOrder(testId, name, price, unit, range, PENDING, null, List.of(), null);
    }

    public LabTestOrder {
        previous = previous == null ? List.of() : List.copyOf(previous);
    }

    public boolean live() {
        return !CANCELLED.equals(status);
    }

    public boolean pending() {
        return PENDING.equals(status);
    }

    /** Records a result. A result already there moves to {@code previous}. */
    public LabTestOrder withResult(LabResult next, Instant at, ActorRef by, String reason) {
        List<LabResult> before = new ArrayList<>(previous);
        if (result != null) before.add(result.replaced(at, by, reason));
        return new LabTestOrder(testId, name, price, unit, range, DONE, next, before, null);
    }

    public LabTestOrder cancel(ActorRef by, Instant at, String reason, String resolution) {
        return new LabTestOrder(testId, name, price, unit, range, CANCELLED, null, previous,
                new Cancellation(by, at, reason, resolution));
    }
}
