package com.turontechnologies.tmedicals.modules.billing.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.entity.Actor;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/**
 * Money actually received or paid back ({@code Transaction} in domain.ts). Never changed once
 * written: a mistake is put right with a refund, not an edit.
 */
@Entity
@Immutable
@Table(name = "payment_transaction")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentTransaction implements Persistable<String> {

    @Id
    private String id;

    @Column(name = "bill_id", nullable = false)
    private String billId;

    @Column(name = "hospital_id", nullable = false)
    private String hospitalId;

    @Column(name = "patient_id", nullable = false)
    private String patientId;

    @Column(nullable = false)
    private BillService service;

    @Column(nullable = false)
    private TransactionType type;

    /** Always positive. {@link #type} says which way the money went. */
    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private PaymentMethod method;

    @Column(nullable = false)
    private String reference;

    @Column(nullable = false)
    private TransactionStatus status;

    @Column(nullable = false)
    private Instant at;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "recorded_by_id", nullable = false)),
        @AttributeOverride(name = "name", column = @Column(name = "recorded_by_name", nullable = false)),
        @AttributeOverride(name = "role", column = @Column(name = "recorded_by_role", nullable = false))
    })
    private Actor recordedBy;

    /** T-Medical's commission, fixed when written. Negative on refunds that return commission. */
    @Column(name = "platform_fee", nullable = false)
    private long platformFee;

    /**
     * How {@code platformFee} was worked out on a successful payment: a percentage, which a refund hands back in
     * part, or a flat fee per payment, which it doesn't. Null on refunds and failed attempts.
     */
    @Column(name = "commission_type", length = 10)
    private com.turontechnologies.tmedicals.modules.platform.entity.CommissionType commissionType;

    public PaymentTransaction(
            String id, Bill bill, TransactionType type, long amount, PaymentMethod method, String reference,
            TransactionStatus status, Instant at, ActorRef recordedBy, long platformFee,
            com.turontechnologies.tmedicals.modules.platform.entity.CommissionType commissionType) {
        this.id = id;
        this.billId = bill.getId();
        this.hospitalId = bill.getHospitalId();
        this.patientId = bill.getPatientId();
        this.service = bill.getService();
        this.type = type;
        this.amount = amount;
        this.method = method;
        this.reference = reference == null ? "" : reference;
        this.status = status;
        this.at = at;
        this.recordedBy = Actor.of(recordedBy);
        this.platformFee = platformFee;
        this.commissionType = commissionType;
    }

    @Override
    public boolean isNew() {
        return true;
    }
}
