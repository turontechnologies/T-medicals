package com.turontechnologies.tmedicals.modules.laboratory.entity;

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

/** {@code LabTask} in domain.ts: the tests a completed consultation asked for, their bill and their results. */
@Entity
@Table(name = "lab_task")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LabTask extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private String patientId;

    @Column(name = "consultation_id", nullable = false, updatable = false)
    private String consultationId;

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private String doctorId;

    @Column(nullable = false)
    private LabTaskStatus status;

    /** Set with {@code paidAt}: kept as a column so the pending list can put paid requests first. */
    @Column(nullable = false)
    private boolean paid;

    @Column(name = "bill_id")
    private String billId;

    @Column(name = "clinical_note", nullable = false, length = 2000)
    private String clinicalNote;

    /** Lower-case test names, for the list's search box. */
    @Column(name = "test_names", nullable = false, length = 2000)
    private String testNames;

    @Convert(converter = LabJson.Tests.class)
    @Column(name = "tests_json", nullable = false, length = Length.LONG32)
    private List<LabTestOrder> tests = new ArrayList<>();

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "started_by_id")),
        @AttributeOverride(name = "name", column = @Column(name = "started_by_name")),
        @AttributeOverride(name = "role", column = @Column(name = "started_by_role"))
    })
    private Actor startedBy;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "completed_by_id")),
        @AttributeOverride(name = "name", column = @Column(name = "completed_by_name")),
        @AttributeOverride(name = "role", column = @Column(name = "completed_by_role"))
    })
    private Actor completedBy;

    /** Set when the whole request is called off: its bill was cancelled, or every test was. */
    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    public LabTask(
            String id, String hospitalId, String patientId, String consultationId, String doctorId,
            String clinicalNote, List<LabTestOrder> tests) {
        setId(id);
        this.hospitalId = hospitalId;
        this.patientId = patientId;
        this.consultationId = consultationId;
        this.doctorId = doctorId;
        this.clinicalNote = clinicalNote == null ? "" : clinicalNote;
        setTests(tests);
        refresh();
    }

    public void attachBill(String billId) {
        this.billId = billId;
    }

    public boolean isCancelled() {
        return status == LabTaskStatus.CANCELLED;
    }

    public boolean isStarted() {
        return startedAt != null;
    }

    public boolean readyToStart() {
        return status == LabTaskStatus.PENDING && paidAt != null;
    }

    public void markPaid(Instant at) {
        if (paidAt == null) paidAt = at;
        paid = true;
    }

    public void start(ActorRef by, Instant at) {
        startedAt = at;
        startedBy = Actor.of(by);
        refresh();
    }

    public void setTest(int index, LabTestOrder test, Instant at) {
        List<LabTestOrder> all = new ArrayList<>(tests);
        all.set(index, test);
        setTests(all);
        refresh();
        if (status == LabTaskStatus.CANCELLED && cancelledAt == null) cancelledAt = at;
    }

    public void complete(ActorRef by, Instant at) {
        completedAt = at;
        completedBy = Actor.of(by);
        refresh();
    }

    /** The bill was cancelled before anything was paid, so nothing was done. */
    public void cancel(Instant at) {
        cancelledAt = at;
        refresh();
    }

    /** The same order of rules as {@code labStatus} in core.ts. */
    public void refresh() {
        List<LabTestOrder> live = tests.stream().filter(LabTestOrder::live).toList();
        if (cancelledAt != null || live.isEmpty()) status = LabTaskStatus.CANCELLED;
        else if (completedAt != null && live.stream().allMatch(t -> LabTestOrder.DONE.equals(t.status()))) {
            status = LabTaskStatus.COMPLETED;
        } else status = startedAt != null ? LabTaskStatus.PROCESSING : LabTaskStatus.PENDING;
    }

    private void setTests(List<LabTestOrder> tests) {
        this.tests = List.copyOf(tests);
        this.testNames = tests.stream().map(t -> t.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining("|"));
        if (testNames.length() > 2000) testNames = testNames.substring(0, 2000);
    }
}
