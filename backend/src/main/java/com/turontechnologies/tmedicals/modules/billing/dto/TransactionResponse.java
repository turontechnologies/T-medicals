package com.turontechnologies.tmedicals.modules.billing.dto;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import java.time.Instant;

/**
 * {@code Transaction} in domain.ts, plus the patient's name for list rows.
 * {@code platformFee} is only set on Super Admin endpoints, and left out otherwise.
 */
public record TransactionResponse(
        String id,
        String billId,
        String hospitalId,
        String patientId,
        String patientName,
        BillService service,
        TransactionType type,
        long amount,
        PaymentMethod method,
        String reference,
        TransactionStatus status,
        Instant at,
        ActorRef recordedBy,
        Long platformFee) {

    public static TransactionResponse from(PaymentTransaction t, String patientName) {
        return new TransactionResponse(
                t.getId(), t.getBillId(), t.getHospitalId(), t.getPatientId(), patientName, t.getService(),
                t.getType(), t.getAmount(), t.getMethod(), t.getReference(), t.getStatus(), t.getAt(),
                t.getRecordedBy().ref(), null);
    }

    /** The same transaction with T-Medical's commission, for Super Admin endpoints. */
    public TransactionResponse withPlatformFee(long fee) {
        return new TransactionResponse(id, billId, hospitalId, patientId, patientName, service, type, amount, method,
                reference, status, at, recordedBy, fee);
    }
}
