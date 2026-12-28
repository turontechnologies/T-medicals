package com.turontechnologies.tmedicals.modules.consultations.service;

import com.turontechnologies.tmedicals.modules.notifications.service.Notifier;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import static com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus.AWAITING_PAYMENT;
import static com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus.CANCELLED;
import static com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus.COMPLETED;
import static com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus.IN_PROGRESS;
import static com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus.WAITING;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.consultations.dto.BookInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.Booked;
import com.turontechnologies.tmedicals.modules.consultations.dto.CompleteInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.Completed;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationResponse;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationRow;
import com.turontechnologies.tmedicals.modules.consultations.dto.Counts;
import com.turontechnologies.tmedicals.modules.consultations.dto.DraftInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.NotesInput;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.consultations.dto.PrescriptionInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.SaveInput;
import com.turontechnologies.tmedicals.modules.consultations.entity.Amendment;
import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation;
import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation.Field;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.consultations.entity.Draft;
import com.turontechnologies.tmedicals.modules.consultations.entity.PrescriptionLine;
import com.turontechnologies.tmedicals.modules.consultations.repository.ConsultationRepository;
import com.turontechnologies.tmedicals.modules.consultations.repository.ConsultationSpecs;
import com.turontechnologies.tmedicals.modules.fees.service.FeesService;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup.Card;
import com.turontechnologies.tmedicals.modules.patients.service.PatientVisits;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PrescriptionRequest;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

/** Consultations of the signed-in hospital (contract §6). */
@Service
@RequiredArgsConstructor
@Transactional
public class ConsultationService {

    private static final String ENTITY = "Consultation";
    private static final String OTHER_DOCTOR = "This consultation is booked with another doctor.";

    private final ConsultationRepository consultations;
    private final IdGenerator ids;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final PatientLookup patients;
    private final PatientVisits visits;
    private final StaffDirectory staff;
    private final FeesService fees;
    private final BillingService billing;
    private final PharmacyTaskService pharmacy;
    private final LabTaskService lab;
    private final Notifier notifier;

    /** The list tabs (contract §6.1). */
    public enum View {
        QUEUE, AWAITING_PAYMENT, COMPLETED_TODAY, ALL;

        public static View parse(String value) {
            return switch (value == null ? "queue" : value) {
                case "queue" -> QUEUE;
                case "awaiting-payment" -> AWAITING_PAYMENT;
                case "completed-today" -> COMPLETED_TODAY;
                case "all" -> ALL;
                default -> throw new BadRequestException("Choose queue, awaiting-payment, completed-today or all.");
            };
        }
    }

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public PageResponse<ConsultationRow> list(
            View view, String doctorId, String q, LocalDate from, LocalDate to, int page, int size) {
        AuthenticatedUser me = requireView();
        var range = calendar.range(from, to);
        Specification<Consultation> spec = Specs.all(base(me), ConsultationSpecs.doctor(doctorId),
                ConsultationSpecs.matching(q), viewSpec(view),
                view == View.ALL ? ConsultationSpecs.between("bookedAt", range.from(), range.to()) : null);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), sort(view));
        Page<Consultation> result = consultations.findAll(spec, pageable);
        return PageResponse.from(new PageImpl<>(rows(result.getContent(), me), pageable, result.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public Counts counts(String doctorId) {
        AuthenticatedUser me = requireView();
        Specification<Consultation> common = Specs.all(base(me), ConsultationSpecs.doctor(doctorId));
        return new Counts(
                consultations.count(Specs.all(common, viewSpec(View.QUEUE))),
                consultations.count(Specs.all(common, viewSpec(View.AWAITING_PAYMENT))),
                consultations.count(Specs.all(common, viewSpec(View.COMPLETED_TODAY))),
                resultsReady(me));
    }

    /** Figures for the dashboard tiles (contract §4.1), counted over what this person may see. */
    public record DashboardCounts(long waiting, long waitingForMe, long inProgress, long awaitingPayment,
            long completedToday) {}

    @Transactional(readOnly = true)
    public DashboardCounts dashboardCounts() {
        AuthenticatedUser me = requireView();
        Specification<Consultation> mine = base(me);
        Specification<Consultation> waiting = Specs.all(mine, ConsultationSpecs.status(EnumSet.of(WAITING)));
        Specification<Consultation> forMe = (root, query, cb) -> cb.or(cb.equal(root.get("doctorId"), me.id()),
                cb.isNull(root.get("doctorId")));
        return new DashboardCounts(
                consultations.count(waiting),
                consultations.count(Specs.all(waiting, forMe)),
                consultations.count(Specs.all(mine, ConsultationSpecs.status(EnumSet.of(IN_PROGRESS)))),
                consultations.count(Specs.all(mine, viewSpec(View.AWAITING_PAYMENT))),
                consultations.count(Specs.all(mine, viewSpec(View.COMPLETED_TODAY))));
    }

    @Transactional(readOnly = true)
    public ConsultationResponse get(String id) {
        AuthenticatedUser me = requireView();
        return view(findVisible(id, me), me);
    }

    /* ---------- Read-only, for Super Admins (contract §16.4). The caller checks access. ---------- */

    /** Every consultation of one patient, newest booking first, with the clinical fields and no actions. */
    @Transactional(readOnly = true)
    public List<ConsultationRow> readOnlyRows(String hospitalId, String patientId) {
        return rows(consultations.findAll(
                Specs.all((root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId),
                        ConsultationSpecs.patient(patientId)),
                Sort.by(Sort.Order.desc("bookedAt"), Sort.Order.desc("id"))), null);
    }

    /** One of the patient's consultations in full, or empty when it isn't theirs. */
    @Transactional(readOnly = true)
    public java.util.Optional<ConsultationResponse> readOnly(String patientId, String id) {
        return consultations.findById(id).filter(c -> c.getPatientId().equals(patientId)).map(c -> view(c, null));
    }

    /** A patient's consultations for the profile's Visits table (contract §5.7). */
    @Transactional(readOnly = true)
    public PageResponse<ConsultationRow> forPatient(String patientId, int page, int size) {
        currentUser.require(Module.CONSULTATION, 3, "view consultation notes");
        AuthenticatedUser me = currentUser.get();
        patients.find(currentUser.hospitalId(), patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient", patientId));
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by(Sort.Order.desc("bookedAt"), Sort.Order.desc("id")));
        Page<Consultation> result =
                consultations.findAll(Specs.all(base(me), ConsultationSpecs.patient(patientId)), pageable);
        return PageResponse.from(new PageImpl<>(rows(result.getContent(), me), pageable, result.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public List<StaffRef> doctors() {
        AuthenticatedUser me = currentUser.get();
        if (level(me, Module.CONSULTATION) < 1 && level(me, Module.PATIENTS) < 2) {
            currentUser.require(Module.CONSULTATION, 1, "view doctors");
        }
        return staff.doctors(currentUser.hospitalId());
    }

    /* ---------- Booking ---------- */

    public Booked book(BookInput in) {
        AuthenticatedUser me = currentUser.get();
        if (level(me, Module.CONSULTATION) < 2 && level(me, Module.PATIENTS) < 2) {
            currentUser.require(Module.CONSULTATION, 2, "book consultations");
        }
        String hospitalId = currentUser.hospitalId();
        Card patient = patients.find(hospitalId, in.patientId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient", in.patientId()));
        if (patient.status() == PatientStatus.PENDING_PAYMENT) {
            throw new ConflictException("Finish this patient’s registration payment first.");
        }
        if (patient.status() == PatientStatus.SUSPENDED) throw new ConflictException("This patient is suspended.");
        consultations.findFirstByPatientIdAndStatusIn(patient.id(), ConsultationStatus.OPEN).ifPresent(open -> {
            throw new ConflictException(
                    "This patient already has an open consultation (%s).".formatted(open.getId()));
        });
        var type = fees.bookableConsultType(hospitalId, in.typeId())
                .orElseThrow(() -> FieldErrorsException.of("typeId", "Choose an active consultation type."));
        String doctorId = blankToNull(in.doctorId());
        if (doctorId != null && staff.activeDoctor(hospitalId, doctorId).isEmpty()) {
            throw FieldErrorsException.of("doctorId", "Choose an active doctor.");
        }

        Consultation c = consultations.save(new Consultation(ids.next(IdSequence.CONSULTATION), hospitalId,
                patient.id(), type.id(), type.name(), type.fee(), doctorId, currentUser.actor(), calendar.now()));
        audit.recordForPatient(hospitalId, patient.id(), "Consultation booked", ENTITY, c.getId(),
                List.of(new FieldChange("Type", null, type.name())));
        Bill bill = billing.create(hospitalId, patient.id(), BillService.CONSULTATION, RefType.CONSULTATION,
                c.getId(), List.of(BillLine.of(type.name() + " consultation", 1, type.fee())));
        c.attachBill(bill.getId());
        return new Booked(view(c, me), billing.view(bill));
    }

    /** The consultation bill is fully paid: the patient joins the queue. Runs in the payment's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void paid(String consultationId, Instant at) {
        consultations.findById(consultationId).filter(c -> c.queue(at)).ifPresent(c -> {
            String text = patients.card(c.getPatientId()).name() + " is in the consultation queue";
            if (c.getDoctorId() != null) {
                notifier.toStaff(c.getHospitalId(), List.of(c.getDoctorId()), NotificationType.CONSULT, text,
                        NotificationLink.consultation(c.getId()), false);
            } else {
                notifier.toTeam(c.getHospitalId(), Module.CONSULTATION, 3, NotificationType.CONSULT, text,
                        NotificationLink.consultation(c.getId()), false);
            }
        });
    }

    /** The consultation bill was cancelled. A consultation not yet started is cancelled with it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void billCancelled(String consultationId, String reason, Instant at) {
        consultations.findById(consultationId).ifPresent(c -> {
            if (c.cancel(at)) {
                audit.recordForPatient(c.getHospitalId(), c.getPatientId(), "Consultation cancelled", ENTITY,
                        c.getId(), List.of(new FieldChange("Reason", null, reason)));
            }
        });
    }

    /* ---------- Seeing the patient ---------- */

    public ConsultationResponse start(String id) {
        currentUser.require(Module.CONSULTATION, 3, "conduct consultations");
        AuthenticatedUser me = currentUser.get();
        Consultation c = lockVisible(id, me);
        switch (c.getStatus()) {
            case AWAITING_PAYMENT -> throw new ConflictException("This consultation isn’t paid yet, so it can’t start.");
            case CANCELLED -> throw new ConflictException("This consultation was cancelled.");
            case COMPLETED -> throw new ConflictException("This consultation is already completed.");
            case IN_PROGRESS -> {
                if (me.id().equals(c.getDoctorId())) return view(c, me); // starting twice is harmless
                throw new ConflictException("%s has already started this consultation.".formatted(doctorName(c)));
            }
            case WAITING -> {
                if (c.getDoctorId() != null && !c.getDoctorId().equals(me.id())) throw new ForbiddenException(OTHER_DOCTOR);
                c.start(me.id(), calendar.now());
                audit.recordForPatient(c.getHospitalId(), c.getPatientId(), "Consultation started", ENTITY, c.getId(),
                        List.of());
            }
        }
        return view(c, me);
    }

    /** Save draft while In progress; an amendment once Completed (contract §6.6). */
    public ConsultationResponse save(String id, SaveInput in) {
        currentUser.require(Module.CONSULTATION, 3, "write consultation notes");
        AuthenticatedUser me = currentUser.get();
        Consultation c = lockVisible(id, me);
        switch (c.getStatus()) {
            case IN_PROGRESS -> {
                if (!me.id().equals(c.getDoctorId())) throw new ForbiddenException(OTHER_DOCTOR);
                List<FieldChange> changes = applyNotes(c, in.notesPart());
                if (in.draft() != null) c.saveDraft(draft(in.draft()));
                audit.recordForPatient(c.getHospitalId(), c.getPatientId(), "Consultation saved", ENTITY, c.getId(),
                        changes.stream().map(ch -> new FieldChange(ch.field(), null, "saved")).toList());
            }
            case COMPLETED -> {
                if (!me.id().equals(c.getDoctorId()) && !seesAll(me)) {
                    throw new ForbiddenException("Only the doctor who saw this patient can amend these notes.");
                }
                if (in.draft() != null) {
                    throw FieldErrorsException.of("draft", "Orders can’t be changed after the consultation is completed.");
                }
                List<FieldChange> changes = applyNotes(c, in.notesPart());
                if (!changes.isEmpty()) {
                    c.amend(new Amendment(calendar.now(), currentUser.actor(), changes));
                    audit.recordForPatient(c.getHospitalId(), c.getPatientId(), "Consultation amended", ENTITY,
                            c.getId(), changes);
                }
            }
            default -> throw new ConflictException("Start the consultation first.");
        }
        return view(c, me);
    }

    public Completed complete(String id, CompleteInput in) {
        currentUser.require(Module.CONSULTATION, 3, "complete consultations");
        AuthenticatedUser me = currentUser.get();
        Consultation c = lockVisible(id, me);
        switch (c.getStatus()) {
            case COMPLETED -> throw new ConflictException("This consultation is already completed.");
            case CANCELLED -> throw new ConflictException("This consultation was cancelled.");
            case IN_PROGRESS -> {
                if (!me.id().equals(c.getDoctorId())) throw new ForbiddenException(OTHER_DOCTOR);
            }
            default -> throw new ConflictException("Start the consultation first.");
        }
        if (in.notes() != null) applyNotes(c, in.notes());
        if (c.getDiagnosis() == null || c.getDiagnosis().isBlank()) {
            throw FieldErrorsException.of("diagnosis", "Add a diagnosis or assessment before finishing.");
        }
        List<PrescriptionInput> rx = in.prescription() == null ? List.of() : in.prescription();
        List<String> tests = in.tests() == null ? List.of() : in.tests();
        checkPrescription(rx);
        List<String> testIds = tests.stream().map(t -> t == null ? "" : t.trim()).toList();
        Instant now = calendar.now();
        PharmacyTask rxTask = rx.isEmpty()
                ? null
                : pharmacy.prescribe(c.getHospitalId(), c.getPatientId(), c.getId(), c.getDoctorId(), rx.stream()
                        .map(r -> new PrescriptionRequest(r.drugId().trim(), r.qty(), clean(r.dose()), clean(r.freq()),
                                clean(r.duration())))
                        .toList());
        LabTask labTask = testIds.isEmpty()
                ? null
                : lab.request(c.getHospitalId(), c.getPatientId(), c.getId(), c.getDoctorId(), testIds,
                        clean(in.labNote()));
        List<String> outcome = new ArrayList<>();
        if (rxTask != null) outcome.add("Pharmacy");
        if (labTask != null) outcome.add("Laboratory");
        c.complete(now, outcome, rxTask == null ? null : rxTask.getId(), labTask == null ? null : labTask.getId());
        visits.visited(c.getPatientId(), now);
        if (rxTask != null && rxTask.getBillId() != null) billing.emailNewBill(rxTask.getBillId());
        if (labTask != null && labTask.getBillId() != null) billing.emailNewBill(labTask.getBillId());
        audit.recordForPatient(c.getHospitalId(), c.getPatientId(), "Consultation completed", ENTITY, c.getId(),
                List.of(new FieldChange("Diagnosis", null, c.getDiagnosis()),
                        new FieldChange("Outcome", null, outcome.isEmpty() ? "No referral" : String.join(" + ", outcome))));
        return new Completed(view(c, me), rxTask == null ? null : pharmacy.view(rxTask),
                labTask == null ? null : lab.view(labTask));
    }

    /** The doctor's own lab results from the last 3 days. Others see none. */
    private List<Counts.ResultReady> resultsReady(AuthenticatedUser me) {
        if (level(me, Module.CONSULTATION) < 3) return List.of();
        return lab.resultsReady(currentUser.hospitalId(), me.id()).stream()
                .map(r -> new Counts.ResultReady(r.labTaskId(), new Counts.Patient(r.patientId(), r.patientName())))
                .toList();
    }

    /* ---------- Who sees what ---------- */

    /**
     * Admins, front desk (consultation below 3) and settings managers see every consultation. A
     * doctor sees their own and unassigned ones that aren't finished ({@code seesAllConsults} in core.ts).
     */
    static boolean seesAll(AuthenticatedUser u) {
        return u.fullAccess() || level(u, Module.CONSULTATION) < 3 || level(u, Module.SETTINGS) >= 3;
    }

    static boolean visible(Consultation c, AuthenticatedUser u) {
        return seesAll(u) || u.id().equals(c.getDoctorId())
                || (c.getDoctorId() == null && c.getStatus() != COMPLETED);
    }

    private Specification<Consultation> base(AuthenticatedUser me) {
        return Specs.all(ConsultationSpecs.inHospital(currentUser.hospitalId()),
                seesAll(me) ? null : ConsultationSpecs.visibleToDoctor(me.id()));
    }

    private Specification<Consultation> viewSpec(View view) {
        return switch (view) {
            case QUEUE -> ConsultationSpecs.status(EnumSet.of(WAITING, IN_PROGRESS));
            case AWAITING_PAYMENT -> ConsultationSpecs.status(EnumSet.of(AWAITING_PAYMENT));
            case COMPLETED_TODAY -> Specs.all(ConsultationSpecs.status(EnumSet.of(COMPLETED)),
                    ConsultationSpecs.between("completedAt", calendar.startOf(calendar.today()), null));
            case ALL -> null;
        };
    }

    /** "In progress" sorts before "Waiting", so the queue shows who is being seen, then the longest wait. */
    private static Sort sort(View view) {
        return switch (view) {
            case QUEUE -> Sort.by(Sort.Order.asc("status"), Sort.Order.asc("queuedAt"), Sort.Order.asc("id"));
            case AWAITING_PAYMENT, ALL -> Sort.by(Sort.Order.desc("bookedAt"), Sort.Order.desc("id"));
            case COMPLETED_TODAY -> Sort.by(Sort.Order.desc("completedAt"), Sort.Order.desc("id"));
        };
    }

    private AuthenticatedUser requireView() {
        currentUser.require(Module.CONSULTATION, 1, "view consultations");
        return currentUser.get();
    }

    private Consultation findVisible(String id, AuthenticatedUser me) {
        return consultations.findByIdAndHospitalId(id, currentUser.hospitalId())
                .filter(c -> visible(c, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private Consultation lockVisible(String id, AuthenticatedUser me) {
        return consultations.lock(id, currentUser.hospitalId())
                .filter(c -> visible(c, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    /* ---------- Notes and orders ---------- */

    private static List<FieldChange> applyNotes(Consultation c, NotesInput in) {
        List<FieldChange> changes = new ArrayList<>();
        add(changes, c, Field.VITALS, in.vitals() == null ? null : new LinkedHashMap<>(in.vitals()));
        add(changes, c, Field.COMPLAINT, in.complaint());
        add(changes, c, Field.HISTORY, in.history());
        add(changes, c, Field.EXAM, in.exam());
        add(changes, c, Field.DIAGNOSIS, in.diagnosis());
        add(changes, c, Field.NOTES, in.notes());
        add(changes, c, Field.FOLLOW_UP, in.followUp());
        return changes;
    }

    private static void add(List<FieldChange> changes, Consultation c, Field f, Object value) {
        if (value == null) return; // not sent: unchanged
        if (value instanceof String s) value = s.trim();
        FieldChange change = c.change(f, value);
        if (change != null) changes.add(change);
    }

    private Draft draft(DraftInput in) {
        List<PrescriptionLine> rx = in.rx() == null
                ? List.of()
                : in.rx().stream()
                        .map(r -> new PrescriptionLine(clean(r.drugId()), r.qty() == null ? 0 : r.qty(),
                                clean(r.dose()), clean(r.freq()), clean(r.duration())))
                        .toList();
        return new Draft(rx, in.tests() == null ? List.of() : List.copyOf(in.tests()), clean(in.labNote()),
                in.step() == null ? 0 : in.step(), calendar.now());
    }

    private static void checkPrescription(List<PrescriptionInput> rx) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (int i = 0; i < rx.size(); i++) {
            PrescriptionInput line = rx.get(i);
            if (line.drugId() == null || line.drugId().isBlank()) {
                errors.put("prescription[%d].drugId".formatted(i), "Choose a drug for every prescription line.");
            }
            if (line.qty() == null || line.qty() < 1) {
                errors.put("prescription[%d].qty".formatted(i), "Enter a quantity of at least 1.");
            }
        }
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);
    }

    /* ---------- Responses ---------- */

    ConsultationResponse view(Consultation c, AuthenticatedUser me) {
        Card p = patients.card(c.getPatientId());
        StaffRef doctor = c.getDoctorId() == null ? null : staff.refs(Set.of(c.getDoctorId())).get(c.getDoctorId());
        BillTotals bill = c.getBillId() == null
                ? null
                : billing.totals(c.getHospitalId(), Set.of(c.getBillId())).get(c.getBillId());
        boolean clinical = me == null || level(me, Module.CONSULTATION) >= 3;
        boolean mine = me != null && me.id().equals(c.getDoctorId());
        return new ConsultationResponse(
                c.getId(), c.getHospitalId(), patientRef(p), c.getPatientId(),
                new ConsultationResponse.Type(c.getTypeId(), c.getTypeName(), c.getTypeFee()), c.getTypeId(), doctor,
                c.getDoctorId(), c.getStatus(), c.getBookedAt(), c.getBookedBy().ref(), c.getQueuedAt(),
                c.getStartedAt(), c.getCompletedAt(), c.getCancelledAt(), c.getBillId(), bill,
                clinical ? c.getVitals() : null, clinical ? c.getComplaint() : null, clinical ? c.getHistory() : null,
                clinical ? c.getExam() : null, clinical ? c.getDiagnosis() : null, clinical ? c.getNotes() : null,
                clinical ? c.getFollowUp() : null, c.getOutcome(), c.getPharmacyTaskId(), c.getLabTaskId(),
                clinical ? c.getAmendments() : null,
                clinical && mine && c.getStatus() == IN_PROGRESS ? c.getDraft() : null,
                me == null
                        ? new ConsultationResponse.Can(false, false, false, false)
                        : new ConsultationResponse.Can(canStart(c, me), mine && c.getStatus() == IN_PROGRESS,
                                c.getStatus() == COMPLETED && level(me, Module.CONSULTATION) >= 3
                                        && (mine || seesAll(me)),
                                canPay(c, me)));
    }

    private List<ConsultationRow> rows(List<Consultation> list, AuthenticatedUser me) {
        if (list.isEmpty()) return List.of();
        String hospitalId = list.getFirst().getHospitalId();
        Map<String, Card> cards = patients.cards(list.stream().map(Consultation::getPatientId).toList());
        Map<String, StaffRef> doctors = staff.refs(
                list.stream().map(Consultation::getDoctorId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<String, BillTotals> bills = billing.totals(hospitalId,
                list.stream().map(Consultation::getBillId).filter(Objects::nonNull).toList());
        boolean clinical = me == null || level(me, Module.CONSULTATION) >= 3;
        return list.stream()
                .map(c -> {
                    BillTotals t = c.getBillId() == null ? null : bills.get(c.getBillId());
                    return new ConsultationRow(c.getId(), c.getStatus(), c.getBookedAt(), c.getQueuedAt(),
                            c.getStartedAt(), c.getCompletedAt(), c.getOutcome(), c.getBillId(),
                            clinical ? c.getDiagnosis() : null, patientRef(cards.get(c.getPatientId())),
                            c.getDoctorId() == null ? null : doctors.get(c.getDoctorId()),
                            new ConsultationRow.Type(c.getTypeId(), c.getTypeName()), t == null ? 0 : t.balance(),
                            me == null
                                    ? new ConsultationRow.Can(false, false, false)
                                    : new ConsultationRow.Can(canStart(c, me),
                                            me.id().equals(c.getDoctorId()) && c.getStatus() == IN_PROGRESS,
                                            canPay(c, me)));
                })
                .toList();
    }

    private static boolean canStart(Consultation c, AuthenticatedUser me) {
        return level(me, Module.CONSULTATION) >= 3 && c.getStatus() == WAITING
                && (c.getDoctorId() == null || c.getDoctorId().equals(me.id()));
    }

    private static boolean canPay(Consultation c, AuthenticatedUser me) {
        return c.getStatus() == AWAITING_PAYMENT && level(me, Module.FINANCE) >= 2;
    }

    private PatientRef patientRef(Card p) {
        return PatientRef.of(p, calendar);
    }

    private String doctorName(Consultation c) {
        StaffRef d = staff.refs(Set.of(c.getDoctorId())).get(c.getDoctorId());
        return d == null ? "Another doctor" : d.name();
    }

    private static int level(AuthenticatedUser u, Module m) {
        return u.level(m.label());
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
