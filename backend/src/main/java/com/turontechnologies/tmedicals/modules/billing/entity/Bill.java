package com.turontechnologies.tmedicals.modules.billing.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.entity.Actor;
import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

/**
 * What a patient was charged for one service. Status and balance are always worked out from the
 * amounts ({@link #totals()}). {@code paid} and {@code refunded} are running sums of this bill's
 * successful transactions, changed only together with a new transaction.
 */
@Entity
@Table(name = "bill")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Bill extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private String patientId;

    @Column(nullable = false, updatable = false)
    private BillService service;

    @Column(name = "ref_type", nullable = false, updatable = false)
    private RefType refType;

    @Column(name = "ref_id", nullable = false, updatable = false)
    private String refId;

    @Column(name = "total_amount", nullable = false)
    private long total;

    @Column(name = "paid_amount", nullable = false)
    private long paid;

    @Column(name = "refunded_amount", nullable = false)
    private long refunded;

    @Column(name = "has_failed_payment", nullable = false)
    private boolean failedAttempt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "created_by_id", nullable = false, updatable = false)),
        @AttributeOverride(name = "name", column = @Column(name = "created_by_name", nullable = false, updatable = false)),
        @AttributeOverride(name = "role", column = @Column(name = "created_by_role", nullable = false, updatable = false))
    })
    private Actor createdBy;

    @ElementCollection
    @CollectionTable(name = "bill_line", joinColumns = @JoinColumn(name = "bill_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<BillLine> lines = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "bill_adjustment", joinColumns = @JoinColumn(name = "bill_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<BillAdjustment> adjustments = new ArrayList<>();

    /* ---------- Cancellation ---------- */

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "cancelled_by_id")),
        @AttributeOverride(name = "name", column = @Column(name = "cancelled_by_name")),
        @AttributeOverride(name = "role", column = @Column(name = "cancelled_by_role"))
    })
    private Actor cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    /* ---------- The latest refund request ---------- */

    @Column(name = "refund_amount")
    private Long refundAmount;

    @Column(name = "refund_reason")
    private String refundReason;

    @Column(name = "refund_status")
    private RefundStatus refundStatus;

    @Column(name = "refund_at")
    private Instant refundAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "refund_by_id")),
        @AttributeOverride(name = "name", column = @Column(name = "refund_by_name")),
        @AttributeOverride(name = "role", column = @Column(name = "refund_by_role"))
    })
    private Actor refundRequestedBy;

    @Column(name = "refund_decided_at")
    private Instant refundDecidedAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "refund_decided_by_id")),
        @AttributeOverride(name = "name", column = @Column(name = "refund_decided_by_name")),
        @AttributeOverride(name = "role", column = @Column(name = "refund_decided_by_role"))
    })
    private Actor refundDecidedBy;

    @Column(name = "refund_note")
    private String refundNote;

    public Bill(
            String id, String hospitalId, String patientId, BillService service, RefType refType, String refId,
            ActorRef createdBy, List<BillLine> lines) {
        setId(id);
        this.hospitalId = hospitalId;
        this.patientId = patientId;
        this.service = service;
        this.refType = refType;
        this.refId = refId;
        this.createdBy = Actor.of(createdBy);
        this.lines.addAll(lines);
        this.total = lines.stream().mapToLong(BillLine::amount).sum();
    }

    public BillTotals totals() {
        return BillTotals.of(total, paid, refunded, isCancelled(), failedAttempt);
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    /** Registration and Consultation bills must be paid in one go. */
    public boolean partialAllowed() {
        return service == BillService.PHARMACY || service == BillService.LABORATORY;
    }

    public boolean refundPending() {
        return refundStatus == RefundStatus.REQUESTED;
    }

    void addPayment(long amount) {
        paid += amount;
    }

    void addRefund(long amount) {
        refunded += amount;
    }

    void markFailedAttempt() {
        failedAttempt = true;
    }

    /** Called with every transaction written for this bill, in the same transaction, so the sums can’t drift. */
    public void apply(PaymentTransaction tx) {
        if (!tx.getBillId().equals(getId())) throw new IllegalArgumentException("Transaction is for another bill");
        if (tx.getStatus() == TransactionStatus.FAILED) markFailedAttempt();
        else if (tx.getType() == TransactionType.PAYMENT) addPayment(tx.getAmount());
        else addRefund(tx.getAmount());
    }

    public void cancel(ActorRef by, Instant at, String reason) {
        cancelledAt = at;
        cancelledBy = Actor.of(by);
        cancelReason = reason;
    }

    public void requestRefund(long amount, String reason, ActorRef by, Instant at) {
        refundAmount = amount;
        refundReason = reason;
        refundStatus = RefundStatus.REQUESTED;
        refundAt = at;
        refundRequestedBy = Actor.of(by);
        refundDecidedAt = null;
        refundDecidedBy = null;
        refundNote = null;
    }

    public void decideRefund(boolean approve, String note, ActorRef by, Instant at) {
        refundStatus = approve ? RefundStatus.APPROVED : RefundStatus.REJECTED;
        refundDecidedAt = at;
        refundDecidedBy = Actor.of(by);
        refundNote = note;
    }

    /** Replaces one line (an approved drug substitution) and records why. */
    public void replaceLine(int index, BillLine after, String reason, ActorRef by, Instant at) {
        BillLine before = lines.get(index);
        lines.set(index, after);
        total += after.amount() - before.amount();
        adjustments.add(new BillAdjustment(
                at, by.id(), by.name(), by.role(), after.description(), before.amount(), after.amount(), reason));
    }

    /** Re-prices one line (fewer drugs billed, a test that couldn't be done) and records why. */
    public void adjustLine(int index, int qty, String reason, ActorRef by, Instant at) {
        BillLine before = lines.get(index);
        BillLine after = before.withQty(qty);
        lines.set(index, after);
        total += after.amount() - before.amount();
        adjustments.add(new BillAdjustment(
                at, by.id(), by.name(), by.role(), before.description(), before.amount(), after.amount(), reason));
    }
}
