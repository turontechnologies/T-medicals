package com.turontechnologies.tmedicals.modules.billing.event;

import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import java.time.Instant;

/**
 * A bill has just become fully paid. Published inside the payment's transaction, so a listener's
 * change (a patient becomes Active, a consultation joins the queue) commits or rolls back with it.
 * Listeners use a plain {@code @EventListener}.
 */
public record BillFullyPaid(
        String billId, String hospitalId, String patientId, BillService service, RefType refType, String refId,
        Instant at) {}
