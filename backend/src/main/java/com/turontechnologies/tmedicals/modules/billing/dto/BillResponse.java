package com.turontechnologies.tmedicals.modules.billing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.entity.RefundStatus;
import java.time.Instant;
import java.util.List;

/** {@code Bill} in domain.ts with its totals, transactions and what the caller may do with it. */
public record BillResponse(
        String id,
        String hospitalId,
        PatientBrief patient,
        String patientId,
        BillService service,
        Ref ref,
        List<BillLine> lines,
        Instant createdAt,
        ActorRef createdBy,
        List<Adjustment> adjustments,
        @JsonInclude(JsonInclude.Include.ALWAYS) Cancellation cancelled,
        @JsonInclude(JsonInclude.Include.ALWAYS) Refund refund,
        BillTotals totals,
        boolean partialAllowed,
        List<TransactionResponse> transactions,
        Can can) {

    public record Ref(RefType type, String id) {}

    public record Adjustment(Instant at, ActorRef by, String line,
            @JsonInclude(JsonInclude.Include.ALWAYS) Long from, long to, String reason) {}

    public record Cancellation(ActorRef by, Instant at, String reason) {}

    public record Refund(long amount, String reason, RefundStatus status, ActorRef requestedBy, Instant at,
            ActorRef decidedBy, Instant decidedAt, String note) {}

    public record Can(boolean pay, boolean payOffline, boolean requestRefund, boolean decideRefund, boolean cancel) {}
}
