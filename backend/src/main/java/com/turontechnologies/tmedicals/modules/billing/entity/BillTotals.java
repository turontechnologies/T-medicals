package com.turontechnologies.tmedicals.modules.billing.entity;

/** {@code BillTotals} in domain.ts: the money on a bill and its status, all derived. */
public record BillTotals(long total, long paid, long refunded, long net, long balance, long credit, BillStatus status) {

    /** The same rules as {@code totals()} in core.ts. */
    public static BillTotals of(long total, long paid, long refunded, boolean cancelled, boolean failedAttempt) {
        long net = paid - refunded;
        BillStatus status;
        if (cancelled) status = BillStatus.CANCELLED;
        else if (refunded > 0 && refunded >= paid && paid > 0) status = BillStatus.REFUNDED;
        else if (total > 0 && net >= total) status = BillStatus.FULLY_PAID;
        else if (total == 0 && net == 0) status = BillStatus.FULLY_PAID;
        else if (net > 0) status = BillStatus.PARTIALLY_PAID;
        else if (failedAttempt) status = BillStatus.FAILED;
        else status = BillStatus.UNPAID;
        long balance = cancelled ? 0 : Math.max(0, total - net);
        return new BillTotals(total, paid, refunded, net, balance, Math.max(0, net - total), status);
    }
}
