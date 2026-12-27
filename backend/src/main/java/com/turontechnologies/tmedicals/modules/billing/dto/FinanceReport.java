package com.turontechnologies.tmedicals.modules.billing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import java.time.LocalDate;
import java.util.List;

/** The Finance overview (contract §10). Money is whole naira. */
public final class FinanceReport {

    private FinanceReport() {}

    /** {@code refundsAwaiting} is left out below finance 3. */
    public record Summary(LocalDate from, LocalDate to, Kpis kpis, List<ServiceAmount> byService,
            List<TransactionResponse> recent, @JsonInclude(JsonInclude.Include.NON_NULL) List<RefundWaiting> refundsAwaiting) {}

    public record Kpis(Count collected, Share online, Amount offline, Count refunded, Outstanding outstanding) {}

    public record Count(long amount, long count) {}

    public record Share(long amount, int percent) {}

    public record Amount(long amount) {}

    public record Outstanding(long amount, long bills) {}

    public record ServiceAmount(BillService service, long amount) {}

    public record RefundWaiting(String billId, long amount, String patientId, String patientName) {}

    public record Series(String granularity, List<Point> points) {}

    /** {@code from} and {@code to} are both included. */
    public record Point(String label, String tip, LocalDate from, LocalDate to, long value) {}
}
