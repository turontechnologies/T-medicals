package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.modules.notifications.service.Notifier;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;
import static com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus.CANCELLED;
import static com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus.COMPLETED;
import static com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus.PENDING;
import static com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus.PROCESSING;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.fees.service.FeesService;
import com.turontechnologies.tmedicals.modules.fees.service.FeesService.OrderableTest;
import com.turontechnologies.tmedicals.modules.laboratory.dto.CancelTestInput;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabCounts;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabResultView;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskResponse;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskRow;
import com.turontechnologies.tmedicals.modules.laboratory.dto.ResultInput;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabFileRef;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabResult;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTestOrder;
import com.turontechnologies.tmedicals.modules.laboratory.entity.ResultFlag;
import com.turontechnologies.tmedicals.modules.laboratory.repository.LabTaskRepository;
import com.turontechnologies.tmedicals.modules.laboratory.repository.LabTaskSpecs;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.patients.service.PatientCredit;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup.Card;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lab requests: raised by completed consultations, paid at the bills desk, worked here (contract §8). */
@Service
@RequiredArgsConstructor
@Transactional
public class LabTaskService {

    private static final String ENTITY = "Lab request";
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    /** How long completed results show in the doctor's "Results ready" callout. */
    private static final Duration RESULTS_READY_FOR = Duration.ofDays(3);

    private final LabTaskRepository tasks;
    private final LabFiles files;
    private final IdGenerator ids;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final PatientLookup patients;
    private final PatientCredit credit;
    private final StaffDirectory staff;
    private final BillingService billing;
    private final FeesService fees;
    private final Notifier notifier;

    /** The list tabs (story LB-01). */
    public enum View {
        PENDING, PROCESSING, COMPLETED_TODAY, HISTORY;

        public static View parse(String value) {
            return switch (value == null ? "pending" : value) {
                case "pending" -> PENDING;
                case "processing" -> PROCESSING;
                case "completed-today" -> COMPLETED_TODAY;
                case "history" -> HISTORY;
                default -> throw new BadRequestException("Choose pending, processing, completed-today or history.");
            };
        }
    }

    /** The task, and what happened to the money of a test that couldn't be done. */
    public record CancelledTest(LabTaskResponse task, long refundRequested, long creditAdded) {

        public String message() {
            if (refundRequested > 0) {
                return "Test cancelled. A refund of %s is waiting for finance approval.".formatted(naira(refundRequested));
            }
            if (creditAdded > 0) return "Test cancelled. %s was added to the patient’s credit.".formatted(naira(creditAdded));
            return "Test cancelled.";
        }
    }

    /** One line of the doctor's "Results ready" callout. */
    public record ReadyResult(String labTaskId, String patientId, String patientName) {}

    /* ---------- For consultations ---------- */

    /**
     * Raises the lab request and its Laboratory bill (each test's current price) when a doctor
     * completes a consultation. Joins the consultation's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LabTask request(
            String hospitalId, String patientId, String consultationId, String doctorId, List<String> testIds,
            String clinicalNote) {
        Map<String, OrderableTest> priced = fees.orderableTests(hospitalId, Set.copyOf(testIds));
        Map<String, String> errors = new LinkedHashMap<>();
        for (int i = 0; i < testIds.size(); i++) {
            if (!priced.containsKey(testIds.get(i))) errors.put("tests[%d]".formatted(i), "Choose a test from the price list.");
        }
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);
        List<LabTestOrder> orders = new LinkedHashSet<>(testIds).stream()
                .map(priced::get)
                .map(t -> LabTestOrder.ordered(t.id(), t.name(), t.price(), t.unit(), t.range()))
                .toList();
        LabTask task = tasks.save(new LabTask(ids.next(IdSequence.LAB_TASK), hospitalId, patientId, consultationId,
                doctorId, clinicalNote, orders));
        Bill bill = billing.create(hospitalId, patientId, BillService.LABORATORY, RefType.LAB, task.getId(),
                orders.stream().map(o -> BillLine.test(o.name(), o.price(), o.testId())).toList());
        task.attachBill(bill.getId());
        audit.recordForPatient(hospitalId, patientId, "Lab request created", ENTITY, task.getId(),
                orders.stream().map(o -> new FieldChange(o.name(), null, o.price())).toList());
        notifier.toTeam(hospitalId, Module.LABORATORY, 2, NotificationType.LAB,
                "New lab request for " + patients.card(patientId).name(), NotificationLink.labTask(task.getId()), false);
        return task;
    }

    /** The task as the caller sees it, for the consultation's complete response. */
    @Transactional(readOnly = true)
    public LabTaskResponse view(LabTask task) {
        return full(task, currentUser.get());
    }

    /** Lab requests this doctor got results for in the last 3 days, latest first (at most 20). */
    @Transactional(readOnly = true)
    public List<ReadyResult> resultsReady(String hospitalId, String doctorId) {
        List<LabTask> done = tasks.completedFor(hospitalId, doctorId, calendar.now().minus(RESULTS_READY_FOR),
                PageRequest.of(0, 20));
        if (done.isEmpty()) return List.of();
        Map<String, Card> cards = patients.cards(done.stream().map(LabTask::getPatientId).toList());
        return done.stream()
                .map(t -> new ReadyResult(t.getId(), t.getPatientId(), cards.get(t.getPatientId()).name()))
                .toList();
    }

    /* ---------- Events from billing ---------- */

    @Transactional(propagation = Propagation.MANDATORY)
    public void billPaid(String taskId, Instant at) {
        tasks.findById(taskId).filter(t -> !t.isCancelled() && t.getPaidAt() == null).ifPresent(t -> {
            t.markPaid(at);
            notifier.toTeam(t.getHospitalId(), Module.LABORATORY, 2, NotificationType.LAB,
                    "Lab request %s is paid and ready to start".formatted(t.getId()), NotificationLink.labTask(t.getId()),
                    false);
        });
    }

    /** Finance cancelled the bill (it had no payments, so nothing was started). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void billCancelled(String taskId, String reason, Instant at) {
        tasks.findById(taskId).filter(t -> !t.isCancelled()).ifPresent(t -> {
            t.cancel(at);
            audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Lab request cancelled", ENTITY, t.getId(),
                    List.of(new FieldChange("Reason", null, reason)));
        });
    }

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public PageResponse<LabTaskRow> list(View view, String q, int page, int size) {
        currentUser.require(Module.LABORATORY, 1, "view lab requests");
        Specification<LabTask> spec = Specs.all(LabTaskSpecs.inHospital(currentUser.hospitalId()), viewSpec(view),
                LabTaskSpecs.matching(q));
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), sort(view));
        return rows(tasks.findAll(spec, pageable), pageable, false);
    }

    @Transactional(readOnly = true)
    public LabCounts counts() {
        currentUser.require(Module.LABORATORY, 1, "view lab requests");
        var mine = LabTaskSpecs.inHospital(currentUser.hospitalId());
        return new LabCounts(
                tasks.count(Specs.all(mine, viewSpec(View.PENDING))),
                tasks.count(Specs.all(mine, viewSpec(View.PENDING), LabTaskSpecs.paid(true))),
                tasks.count(Specs.all(mine, viewSpec(View.PROCESSING))),
                tasks.count(Specs.all(mine, viewSpec(View.COMPLETED_TODAY))),
                tasks.count(Specs.all(mine, viewSpec(View.HISTORY))));
    }

    @Transactional(readOnly = true)
    public LabTaskResponse get(String id) {
        AuthenticatedUser me = currentUser.get();
        if (level(me, Module.LABORATORY) < 1 && level(me, Module.CONSULTATION) < 3) {
            currentUser.require(Module.LABORATORY, 1, "view lab requests");
        }
        LabTask t = tasks.findByIdAndHospitalId(id, currentUser.hospitalId())
                .filter(x -> visible(x, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
        return full(t, me);
    }

    /** The profile's lab section (contract §5.9): consultation 3 or laboratory 1. */
    @Transactional(readOnly = true)
    public PageResponse<LabTaskRow> forPatient(String patientId, int page, int size) {
        AuthenticatedUser me = currentUser.get();
        if (level(me, Module.CONSULTATION) < 3 && level(me, Module.LABORATORY) < 1) {
            currentUser.require(Module.LABORATORY, 1, "view lab results");
        }
        patients.find(currentUser.hospitalId(), patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient", patientId));
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), NEWEST);
        return rows(tasks.findAll(Specs.all(LabTaskSpecs.inHospital(currentUser.hospitalId()),
                LabTaskSpecs.patient(patientId)), pageable), pageable, true);
    }

    /* ---------- Read-only, for Super Admins (contract §16.4). The caller checks access. ---------- */

    /** Every lab request of one patient, newest first, with its results and no actions. */
    @Transactional(readOnly = true)
    public List<LabTaskRow> readOnlyRows(String hospitalId, String patientId) {
        return rows(hospitalId, tasks.findAll(Specs.all(LabTaskSpecs.inHospital(hospitalId),
                LabTaskSpecs.patient(patientId)), NEWEST), true);
    }

    /** One lab request of this patient, with every action off. Empty when it isn't theirs. */
    @Transactional(readOnly = true)
    public Optional<LabTaskResponse> readOnly(String patientId, String id) {
        return tasks.findById(id).filter(t -> t.getPatientId().equals(patientId)).map(t -> full(t, null));
    }

    /* ---------- Working a request ---------- */

    public LabTaskResponse start(String id) {
        currentUser.require(Module.LABORATORY, 2, "process lab requests");
        LabTask t = lockOpen(id);
        if (t.isStarted()) throw new ConflictException("This request is already being processed.");
        if (bill(t).status() != BillStatus.FULLY_PAID) {
            throw new ConflictException("Investigations can’t start until the bill is fully paid.");
        }
        t.start(currentUser.actor(), calendar.now());
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Lab processing started", ENTITY, t.getId(), List.of());
        return full(t, currentUser.get());
    }

    /** Records a test's result. Replacing one needs a reason, and the old result is kept in {@code previous}. */
    public LabTaskResponse enterResult(String id, int index, ResultInput in) {
        currentUser.require(Module.LABORATORY, 2, "enter results");
        LabTask t = lock(id);
        if (t.isCancelled()) throw new ConflictException("This lab request was cancelled.");
        if (!t.isStarted()) throw new ConflictException("Start processing first.");
        LabTestOrder test = test(t, index);
        if (!test.live()) throw new ConflictException("This test was cancelled.");
        String value = trim(in.value());
        String flag = trim(in.flag());
        String reason = trim(in.reason());
        Map<String, String> errors = new LinkedHashMap<>();
        if (value.isEmpty()) errors.put("value", "Enter a result.");
        if (!ResultFlag.ALL.contains(flag)) errors.put("flag", "Choose Normal, High, Low, Abnormal or Critical.");
        if (test.result() != null && reason.isEmpty()) errors.put("reason", "Give a reason for changing a recorded result.");
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);

        Instant now = calendar.now();
        ActorRef me = currentUser.actor();
        LabFileRef file = files.resolve(t.getHospitalId(), t.getId(), in.file(),
                test.result() == null ? null : test.result().file());
        LabResult result = LabResult.of(value, flag, trim(in.comment()), file, me, now);
        boolean correcting = test.result() != null;
        t.setTest(index, test.withResult(result, now, me, correcting ? reason : null), now);
        List<FieldChange> changes = new ArrayList<>();
        changes.add(new FieldChange(test.name(), correcting ? test.result().value() : null, value));
        if (correcting) changes.add(new FieldChange("Reason", null, reason));
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(),
                correcting ? "Lab result corrected" : "Lab result recorded", ENTITY, t.getId(), changes);
        boolean wasCritical = correcting && ResultFlag.CRITICAL.equals(test.result().flag());
        if (ResultFlag.CRITICAL.equals(flag) && !wasCritical) {
            notifier.toStaff(t.getHospitalId(), List.of(t.getDoctorId()), NotificationType.LAB,
                    "Critical result for %s: %s %s".formatted(patients.card(t.getPatientId()).name(), test.name(), value),
                    NotificationLink.labTask(t.getId()), true);
        }
        return full(t, currentUser.get());
    }

    /**
     * "Can't do test" (story LB-02). Its bill line is struck out. What was paid for it is either
     * sent to finance as a refund request or kept as credit on the patient's account.
     */
    public CancelledTest cancelTest(String id, int index, CancelTestInput in) {
        currentUser.require(Module.LABORATORY, 2, "cancel tests");
        LabTask t = lockOpen(id);
        LabTestOrder test = test(t, index);
        if (!test.live()) throw new ConflictException("This test was cancelled.");
        if (!test.pending()) throw new ConflictException("This test already has a result.");
        String reason = trim(in.reason());
        String resolution = in.resolution() == null || in.resolution().isBlank() ? "refund" : in.resolution().trim();
        Map<String, String> errors = new LinkedHashMap<>();
        if (reason.isEmpty()) errors.put("reason", "Give a reason.");
        if (!resolution.equals("refund") && !resolution.equals("credit")) errors.put("resolution", "Choose refund or credit.");
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);

        Instant now = calendar.now();
        // Update the task first, so billing events from the change find it already settled.
        t.setTest(index, test.cancel(currentUser.actor(), now, reason, resolution), now);
        boolean refund = resolution.equals("refund");
        long over = billing.strikeTestLine(t.getBillId(), test.testId(), "%s cancelled: %s".formatted(test.name(), reason),
                refund);
        if (over > 0 && !refund) credit.add(t.getPatientId(), over, "%s cancelled: %s".formatted(test.name(), reason));
        if (t.isCancelled() && bill(t).net() == 0) billing.serviceCancelled(t.getBillId(), "Every test was cancelled");
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Lab test cancelled", ENTITY, t.getId(),
                List.of(new FieldChange(test.name(), "Pending", "Cancelled"), new FieldChange("Reason", null, reason),
                        new FieldChange("Resolution", null, over > 0 ? resolution : "Nothing paid")));
        return new CancelledTest(full(t, currentUser.get()), refund ? over : 0, refund ? 0 : over);
    }

    public LabTaskResponse complete(String id) {
        currentUser.require(Module.LABORATORY, 2, "complete lab requests");
        LabTask t = lockOpen(id);
        if (!t.isStarted() || t.getTests().stream().anyMatch(LabTestOrder::pending)) {
            throw new ConflictException("Record a result for every test, or cancel the ones you can’t do.");
        }
        t.complete(currentUser.actor(), calendar.now());
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Lab request completed", ENTITY, t.getId(), List.of());
        notifier.toStaff(t.getHospitalId(), List.of(t.getDoctorId()), NotificationType.LAB,
                "Results ready for %s (%s)".formatted(patients.card(t.getPatientId()).name(), t.getId()),
                NotificationLink.labTask(t.getId()), true);
        return full(t, currentUser.get());
    }

    /* ---------- Helpers ---------- */

    private Specification<LabTask> viewSpec(View view) {
        return switch (view) {
            case PENDING -> LabTaskSpecs.status(EnumSet.of(PENDING));
            case PROCESSING -> LabTaskSpecs.status(EnumSet.of(PROCESSING));
            case COMPLETED_TODAY -> Specs.all(LabTaskSpecs.status(EnumSet.of(COMPLETED)),
                    LabTaskSpecs.completedSince(calendar.startOf(calendar.today())));
            case HISTORY -> LabTaskSpecs.status(EnumSet.of(COMPLETED, CANCELLED));
        };
    }

    /** Pending: paid first, then oldest. Processing: oldest first. Finished: latest first. */
    private static Sort sort(View view) {
        return switch (view) {
            case PENDING -> Sort.by(Sort.Order.desc("paid"), Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case PROCESSING -> Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case COMPLETED_TODAY -> Sort.by(Sort.Order.desc("completedAt"), Sort.Order.desc("id"));
            case HISTORY -> NEWEST;
        };
    }

    /** Lab staff see every request; a doctor (consultation 3) sees their own. */
    private static boolean visible(LabTask t, AuthenticatedUser me) {
        return level(me, Module.LABORATORY) >= 1
                || (level(me, Module.CONSULTATION) >= 3 && me.id().equals(t.getDoctorId()));
    }

    private LabTask lock(String id) {
        AuthenticatedUser me = currentUser.get();
        return tasks.lock(id, currentUser.hospitalId())
                .filter(t -> visible(t, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    /** Locked, and still open to work. */
    private LabTask lockOpen(String id) {
        LabTask t = lock(id);
        if (t.isCancelled()) throw new ConflictException("This lab request was cancelled.");
        if (t.getStatus() == COMPLETED) throw new ConflictException("This lab request is already completed.");
        return t;
    }

    private static LabTestOrder test(LabTask t, int index) {
        if (index < 0 || index >= t.getTests().size()) throw new ResourceNotFoundException("Lab test", index);
        return t.getTests().get(index);
    }

    private BillTotals bill(LabTask t) {
        return billing.totals(t.getHospitalId(), Set.of(t.getBillId())).get(t.getBillId());
    }

    private LabResultView result(LabResult r) {
        return r == null ? null : new LabResultView(r.value(), r.flag(), r.comment(), files.view(r.file()), r.by(), r.at(),
                r.replacedAt(), r.replacedBy(), r.reason());
    }

    LabTaskResponse full(LabTask t, AuthenticatedUser me) {
        Card p = patients.card(t.getPatientId());
        StaffRef doctor = staff.refs(Set.of(t.getDoctorId())).get(t.getDoctorId());
        BillTotals bill = t.getBillId() == null ? null : bill(t);
        List<LabTaskResponse.Test> tests = t.getTests().stream()
                .map(x -> new LabTaskResponse.Test(x.testId(), x.name(), x.price(), x.unit(), x.range(), x.status(),
                        result(x.result()), x.previous().stream().map(this::result).toList(), x.cancelled()))
                .toList();
        boolean worker = level(me, Module.LABORATORY) >= 2;
        boolean anyPending = t.getTests().stream().anyMatch(LabTestOrder::pending);
        LabTaskStatus s = t.getStatus();
        var can = new LabTaskResponse.Can(
                worker && s == PENDING && bill != null && bill.status() == BillStatus.FULLY_PAID,
                worker && t.isStarted() && !t.isCancelled(),
                worker && (s == PENDING || s == PROCESSING) && anyPending,
                worker && s == PROCESSING && !anyPending);
        return new LabTaskResponse(t.getId(), t.getHospitalId(), PatientRef.of(p, calendar), t.getPatientId(),
                t.getConsultationId(), doctor, t.getDoctorId(), s, t.readyToStart(), t.getCreatedAt(), t.getPaidAt(),
                t.getStartedAt(), t.getStartedBy() == null ? null : t.getStartedBy().ref(), t.getCompletedAt(),
                t.getCompletedBy() == null ? null : t.getCompletedBy().ref(), t.getCancelledAt(), t.getClinicalNote(),
                tests, t.getBillId(), bill, can);
    }

    private PageResponse<LabTaskRow> rows(Page<LabTask> page, Pageable pageable, boolean withResults) {
        return PageResponse.from(new PageImpl<>(rows(currentUser.hospitalId(), page.getContent(), withResults), pageable,
                page.getTotalElements()));
    }

    private List<LabTaskRow> rows(String hospitalId, List<LabTask> list, boolean withResults) {
        if (list.isEmpty()) return List.of();
        Map<String, Card> cards = patients.cards(list.stream().map(LabTask::getPatientId).toList());
        Map<String, StaffRef> doctors = staff.refs(list.stream().map(LabTask::getDoctorId).collect(Collectors.toSet()));
        Map<String, BillTotals> bills = billing.totals(hospitalId,
                list.stream().map(LabTask::getBillId).filter(Objects::nonNull).toList());
        return list.stream()
                .map(t -> {
                    BillTotals b = t.getBillId() == null ? null : bills.get(t.getBillId());
                    List<LabTaskRow.Result> results = withResults
                            ? t.getTests().stream()
                                    .map(x -> new LabTaskRow.Result(x.testId(), x.name(), x.status(),
                                            x.result() == null ? null : x.result().value(),
                                            x.result() == null ? null : x.result().flag(), x.unit(), x.range(),
                                            x.result() == null ? null : x.result().at()))
                                    .toList()
                            : null;
                    return new LabTaskRow(t.getId(), t.getStatus(), t.getCreatedAt(), t.getPaidAt(), t.getCompletedAt(),
                            t.getConsultationId(), t.getBillId(), PatientRef.of(cards.get(t.getPatientId()), calendar),
                            doctors.get(t.getDoctorId()), t.getTests().stream().map(LabTestOrder::name).toList(),
                            b == null ? 0 : b.total(), b == null ? null : b.status(), t.readyToStart(), results);
                })
                .toList();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** 0 for no signed-in staff member: the read-only views for Super Admins offer no actions. */
    private static int level(AuthenticatedUser u, Module m) {
        return u == null ? 0 : u.level(m.label());
    }
}
