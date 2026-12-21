package com.turontechnologies.tmedicals.modules.billing.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.entity.Actor;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** One Paystack checkout. Settled once: verifying again, or a late webhook, finds it already done. */
@Entity
@Table(name = "online_payment")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OnlinePayment implements Persistable<String> {

    @Id
    private String reference;

    @Column(name = "bill_id", nullable = false)
    private String billId;

    @Column(name = "hospital_id", nullable = false)
    private String hospitalId;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private String currency;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private OnlinePaymentStatus status;

    @Column(name = "transaction_id")
    private String transactionId;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "started_by_id", nullable = false)),
        @AttributeOverride(name = "name", column = @Column(name = "started_by_name", nullable = false)),
        @AttributeOverride(name = "role", column = @Column(name = "started_by_role", nullable = false))
    })
    private Actor startedBy;

    @Column(name = "settled_at")
    private Instant settledAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public OnlinePayment(
            String reference, Bill bill, long amount, String currency, String email, ActorRef startedBy) {
        this.reference = reference;
        this.billId = bill.getId();
        this.hospitalId = bill.getHospitalId();
        this.amount = amount;
        this.currency = currency;
        this.email = email;
        this.status = OnlinePaymentStatus.PENDING;
        this.startedBy = Actor.of(startedBy);
    }

    @Override
    public String getId() {
        return reference;
    }

    @Override
    public boolean isNew() {
        return version == null;
    }

    public boolean isSettled() {
        return status != OnlinePaymentStatus.PENDING;
    }

    public void settle(OnlinePaymentStatus to, String transactionId, Instant at) {
        this.status = to;
        this.transactionId = transactionId;
        this.settledAt = at;
    }
}
