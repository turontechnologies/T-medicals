package com.turontechnologies.tmedicals.modules.billing.dto;

import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.RefundStatus;
import java.time.Instant;

/** One line of a bill list. {@code refundStatus} is left out when there is no refund. */
public record BillRow(
        String id, BillService service, Instant createdAt, String patientId, PatientBrief patient, BillTotals totals,
        RefundStatus refundStatus) {}
