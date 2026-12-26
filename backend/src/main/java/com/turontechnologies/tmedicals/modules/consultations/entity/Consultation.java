package com.turontechnologies.tmedicals.modules.consultations.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;

/**
 * A patient's visit to a doctor. The status only moves forward; each move is a method here, so the
 * rules about who may do what live in the service and the order of states lives in one place.
 */
@Entity
@Table(name = "consultation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Consultation extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private String patientId;

    @Column(name = "type_id", nullable = false, updatable = false)
    private String typeId;

    /** Copied at booking, so renaming or repricing a type doesn't rewrite past visits. */
    @Column(name = "type_name", nullable = false, updatable = false)
    private String typeName;

    @Column(name = "type_fee", nullable = false, updatable = false)
    private long typeFee;

    /** Null for "any doctor" until someone starts it. */
    @Column(name = "doctor_id")
    private String doctorId;

    @Column(nullable = false)
    private ConsultationStatus status;

    @Column(name = "booked_at", nullable = false, updatable = false)
    private Instant bookedAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "booked_by_id", nullable = false, updatable = false)),
        @AttributeOverride(name = "name", column = @Column(name = "booked_by_name", nullable = false, updatable = false)),
        @AttributeOverride(name = "role", column = @Column(name = "booked_by_role", nullable = false, updatable = false))
    })
    private Actor bookedBy;

    @Column(name = "queued_at")
    private Instant queuedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "bill_id")
    private String billId;

    @Convert(converter = JsonColumns.VitalsJson.class)
    @Column(name = "vitals_json", nullable = false, length = Length.LONG32)
    private Map<String, Object> vitals = new LinkedHashMap<>();

    @Column(length = Length.LONG32)
    private String complaint;

    @Column(length = Length.LONG32)
    private String history;

    @Column(length = Length.LONG32)
    private String exam;

    @Column(length = Length.LONG32)
    private String diagnosis;

    @Column(length = Length.LONG32)
    private String notes;

    @Column(name = "follow_up", length = Length.LONG32)
    private String followUp;

    @Convert(converter = JsonColumns.OutcomeJson.class)
    @Column(name = "outcome_json", length = Length.LONG32)
    private List<String> outcome;

    @Column(name = "pharmacy_task_id")
    private String pharmacyTaskId;

    @Column(name = "lab_task_id")
    private String labTaskId;

    @Convert(converter = JsonColumns.AmendmentsJson.class)
    @Column(name = "amendments_json", nullable = false, length = Length.LONG32)
    private List<Amendment> amendments = new ArrayList<>();

    @Convert(converter = JsonColumns.DraftJson.class)
    @Column(name = "draft_json", length = Length.LONG32)
    private Draft draft;

    public Consultation(
            String id, String hospitalId, String patientId, String typeId, String typeName, long typeFee,
            String doctorId, ActorRef bookedBy, Instant at) {
        setId(id);
        this.hospitalId = hospitalId;
        this.patientId = patientId;
        this.typeId = typeId;
        this.typeName = typeName;
        this.typeFee = typeFee;
        this.doctorId = doctorId;
        this.bookedBy = Actor.of(bookedBy);
        this.bookedAt = at;
        this.status = ConsultationStatus.AWAITING_PAYMENT;
    }

    public void attachBill(String billId) {
        this.billId = billId;
    }

    /** The bill is fully paid. Does nothing unless it was waiting for that. */
    public boolean queue(Instant at) {
        if (status != ConsultationStatus.AWAITING_PAYMENT) return false;
        status = ConsultationStatus.WAITING;
        queuedAt = at;
        return true;
    }

    public void start(String doctorId, Instant at) {
        this.status = ConsultationStatus.IN_PROGRESS;
        this.doctorId = doctorId;
        this.startedAt = at;
    }

    /** Its bill was cancelled before the patient was seen. */
    public boolean cancel(Instant at) {
        if (status != ConsultationStatus.AWAITING_PAYMENT && status != ConsultationStatus.WAITING) return false;
        status = ConsultationStatus.CANCELLED;
        cancelledAt = at;
        return true;
    }

    public void complete(Instant at, List<String> outcome, String pharmacyTaskId, String labTaskId) {
        this.pharmacyTaskId = pharmacyTaskId;
        this.labTaskId = labTaskId;
        this.status = ConsultationStatus.COMPLETED;
        this.completedAt = at;
        this.outcome = List.copyOf(outcome);
        this.draft = null;
    }

    public void saveDraft(Draft draft) {
        this.draft = draft;
    }

    public void amend(Amendment amendment) {
        List<Amendment> all = new ArrayList<>(amendments);
        all.add(amendment);
        amendments = all;
    }

    /* ---------- Clinical notes, by field ---------- */

    /** The clinical fields, in wizard order, with the labels amendments use. */
    public enum Field {
        VITALS("Vitals"),
        COMPLAINT("Complaint"),
        HISTORY("History"),
        EXAM("Examination"),
        DIAGNOSIS("Diagnosis"),
        NOTES("Notes"),
        FOLLOW_UP("Follow-up");

        public final String label;

        Field(String label) {
            this.label = label;
        }
    }

    public Object get(Field f) {
        return switch (f) {
            case VITALS -> vitals;
            case COMPLAINT -> complaint;
            case HISTORY -> history;
            case EXAM -> exam;
            case DIAGNOSIS -> diagnosis;
            case NOTES -> notes;
            case FOLLOW_UP -> followUp;
        };
    }

    @SuppressWarnings("unchecked")
    public void set(Field f, Object value) {
        switch (f) {
            case VITALS -> vitals = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>((Map<String, Object>) value);
            case COMPLAINT -> complaint = (String) value;
            case HISTORY -> history = (String) value;
            case EXAM -> exam = (String) value;
            case DIAGNOSIS -> diagnosis = (String) value;
            case NOTES -> notes = (String) value;
            case FOLLOW_UP -> followUp = (String) value;
        }
    }

    /** Sets a field and returns the change, or null if the value is the same. */
    public FieldChange change(Field f, Object value) {
        Object before = get(f);
        if (java.util.Objects.equals(before, value)) return null;
        set(f, value);
        return new FieldChange(f.label, before, value);
    }
}
