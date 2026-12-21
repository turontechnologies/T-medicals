package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.entity.Actor;
import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;

/** {@code PharmacyTask} in domain.ts: a prescription from a completed consultation, its bill and its dispensing. */
@Entity
@Table(name = "pharmacy_task")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PharmacyTask extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private String patientId;

    @Column(name = "consultation_id", nullable = false, updatable = false)
    private String consultationId;

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private String doctorId;

    @Column(nullable = false)
    private PharmacyTaskStatus status;

    /** Set once the bill is fully paid. Dispensing checks the bill itself as well. */
    @Column(nullable = false)
    private boolean paid;

    @Column(name = "bill_id")
    private String billId;

    /** Lower-case drug names, for the list's search box. */
    @Column(name = "drug_names", nullable = false, length = 2000)
    private String drugNames;

    @Convert(converter = TaskJson.Items.class)
    @Column(name = "items_json", nullable = false, length = Length.LONG32)
    private List<PrescriptionItem> items = new ArrayList<>();

    @Convert(converter = TaskJson.Dispensings.class)
    @Column(name = "dispensings_json", nullable = false, length = Length.LONG32)
    private List<Dispensing> dispensings = new ArrayList<>();

    @Column(name = "completed_at")
    private Instant completedAt;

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

    public PharmacyTask(
            String id, String hospitalId, String patientId, String consultationId, String doctorId,
            List<PrescriptionItem> items) {
        setId(id);
        this.hospitalId = hospitalId;
        this.patientId = patientId;
        this.consultationId = consultationId;
        this.doctorId = doctorId;
        setItems(items);
        refresh();
    }

    public void attachBill(String billId) {
        this.billId = billId;
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    public void markPaid() {
        paid = true;
        refresh();
    }

    public void setItem(int index, PrescriptionItem item) {
        List<PrescriptionItem> all = new ArrayList<>(items);
        all.set(index, item);
        setItems(all);
        refresh();
    }

    public void dispensed(Dispensing d, List<PrescriptionItem> after, Instant at) {
        List<Dispensing> all = new ArrayList<>(dispensings);
        all.add(d);
        dispensings = all;
        setItems(after);
        refresh();
        if (status == PharmacyTaskStatus.COMPLETED) completedAt = at;
    }

    public void cancel(ActorRef by, Instant at, String reason) {
        cancelledAt = at;
        cancelledBy = Actor.of(by);
        cancelReason = reason;
        refresh();
    }

    /** The same order of rules as {@code pharmStatus} in core.ts. */
    public void refresh() {
        if (isCancelled()) status = PharmacyTaskStatus.CANCELLED;
        else if (items.stream().anyMatch(PrescriptionItem::subPending)) status = PharmacyTaskStatus.AWAITING_DOCTOR;
        else if (items.stream().allMatch(i -> i.dispensed() >= i.billQty())) status = PharmacyTaskStatus.COMPLETED;
        else if (items.stream().anyMatch(i -> i.dispensed() > 0)) status = PharmacyTaskStatus.PARTIALLY_FULFILLED;
        else status = paid ? PharmacyTaskStatus.PROCESSING : PharmacyTaskStatus.PENDING;
    }

    private void setItems(List<PrescriptionItem> items) {
        this.items = List.copyOf(items);
        this.drugNames = items.stream().map(i -> i.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining("|"));
        if (drugNames.length() > 2000) drugNames = drugNames.substring(0, 2000);
    }
}
