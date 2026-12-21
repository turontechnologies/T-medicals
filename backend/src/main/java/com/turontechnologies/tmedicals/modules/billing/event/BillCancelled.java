package com.turontechnologies.tmedicals.modules.billing.event;

import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import java.time.Instant;

/**
 * A bill was cancelled. Published inside the cancelling transaction, so the record it was for
 * (a consultation not yet started, say) is cancelled with it or not at all.
 */
public record BillCancelled(
        String billId, String hospitalId, String patientId, BillService service, RefType refType, String refId,
        String reason, Instant at) {}
