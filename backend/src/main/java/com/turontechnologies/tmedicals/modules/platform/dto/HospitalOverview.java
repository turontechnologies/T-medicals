package com.turontechnologies.tmedicals.modules.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** The summary cards of every tab on the platform hospital page (contract §16.3). Money is whole naira. */
public record HospitalOverview(Details details, Patients patients, Staff staff, Transactions transactions,
        Activity activity) {

    public record Details(long patients, long activeStaff, long consultationsCompleted, long collectedThisMonth) {}

    public record Patients(long total, long active, long pendingPayment, long suspended) {}

    public record Staff(long total, long activeAccounts, long doctors, long invitedOrDisabled) {}

    public record Transactions(long collectedThisMonth, long collectedAllTime, long commissionThisMonth,
            long refundsThisMonth, String commissionText) {}

    /** {@code lastActivityAt} is null while nothing has been logged. */
    public record Activity(long eventsThisMonth, @JsonInclude(JsonInclude.Include.ALWAYS) Instant lastActivityAt,
            long peopleActiveThisMonth, long recordViewsByTMedical) {}
}
