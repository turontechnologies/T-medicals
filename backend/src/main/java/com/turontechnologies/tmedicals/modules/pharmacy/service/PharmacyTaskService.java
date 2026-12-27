package com.turontechnologies.tmedicals.modules.pharmacy.service;

import com.turontechnologies.tmedicals.modules.notifications.service.Notifier;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.AWAITING_DOCTOR;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.CANCELLED;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.COMPLETED;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.PARTIALLY_FULFILLED;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.PENDING;
import static com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus.PROCESSING;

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
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup.Card;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.BillQtyInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyCounts;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskRow;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.SubstitutionInput;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Dispensing;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Drug;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PrescriptionItem;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Substitution;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.DrugRepository;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskRepository;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskSpecs;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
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

/** Prescriptions: created by completed consultations, paid at the bills desk, dispensed here (contract §7.1–7.8). */
@Service
@RequiredArgsConstructor
@Transactional
public class PharmacyTaskService {

    private static final String ENTITY = "Prescription";
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final Set<PharmacyTaskStatus> OPEN =
            EnumSet.of(PENDING, PROCESSING, PARTIALLY_FULFILLED, AWAITING_DOCTOR);

    private final PharmacyTaskRepository tasks;
    private final DrugRepository drugs;
    private final IdGenerator ids;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final BillingService billing;
    private final Notifier notifier;

    /** The list tabs. {@code open} is everything not finished: the prototype's first tab. */
    public enum View {
        OPEN, PENDING, READY, AWAITING_DOCTOR, COMPLETED_TODAY, HISTORY;

        public static View parse(String value) {
            return switch (value == null ? "open" : value) {
                case "open" -> OPEN;
                case "pending" -> PENDING;
                case "ready" -> READY;
                case "awaiting-doctor" -> AWAITING_DOCTOR;
                case "completed-today" -> COMPLETED_TODAY;
                case "history" -> HISTORY;
                default -> throw new BadRequestException(
                        "Choose open, pending, ready, awaiting-doctor, completed-today or history.");
            };
        }
    }

    /** The task and, when its bill was paid, the refund now waiting for finance. */
    public record Cancelled(PharmacyTaskResponse task, long refundRequested) {}

    /* ---------- For consultations ---------- */

    /**
     * Raises the prescription and its Pharmacy bill (each drug's current price × quantity) when a
     * doctor completes a consultation. Joins the consultation's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PharmacyTask prescribe(
            String hospitalId, String patientId, String consultationId, String doctorId,
            List<PrescriptionRequest> lines) {
        Map<String, Drug> byId = drugs.findByHospitalIdAndIdIn(hospitalId,
                        lines.stream().map(PrescriptionRequest::drugId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Drug::getId, Function.identity()));
        Map<String, String> errors = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!byId.containsKey(lines.get(i).drugId())) {
                errors.put("prescription[%d].drugId".formatted(i), "Choose a drug for every prescription line.");
            }
        }
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);
        List<String> allergies = patients.card(patientId).allergies();
        for (PrescriptionRequest line : lines) {
            String name = byId.get(line.drugId()).getName();
            Allergies.clash(allergies, name).ifPresent(a -> {
                throw new ConflictException("%s clashes with the patient’s allergy to %s.".formatted(name, a));
            });
        }
        List<PrescriptionItem> items = lines.stream()
                .map(l -> new PrescriptionItem(l.drugId(), byId.get(l.drugId()).getName(), l.dose(), l.freq(),
                        l.duration(), l.qty(), l.qty(), 0, null))
                .toList();
        PharmacyTask task = tasks.save(new PharmacyTask(ids.next(IdSequence.PHARMACY_TASK), hospitalId, patientId,
                consultationId, doctorId, items));
        List<BillLine> billLines = items.stream()
                .map(i -> BillLine.drug(i.name() + " × " + i.qty(), i.qty(), byId.get(i.drugId()).getPrice(),
                        i.drugId()))
                .toList();
        Bill bill = billing.create(hospitalId, patientId, BillService.PHARMACY, RefType.PHARMACY, task.getId(),
                billLines);
        task.attachBill(bill.getId());
        audit.recordForPatient(hospitalId, patientId, "Prescription created", ENTITY, task.getId(),
                items.stream().map(i -> new FieldChange(i.name(), null, i.qty())).toList());
        notifier.toTeam(hospitalId, Module.PHARMACY, 2, NotificationType.PHARMACY,
                "New prescription for " + patients.card(patientId).name(), NotificationLink.pharmacyTask(task.getId()),
                false);
        return task;
    }

    /** The task as the caller sees it, for the consultation's complete response. */
    @Transactional(readOnly = true)
    public PharmacyTaskResponse view(PharmacyTask task) {
        return full(task, currentUser.get());
    }

    /* ---------- Events from billing ---------- */

    @Transactional(propagation = Propagation.MANDATORY)
    public void billPaid(String taskId) {
        tasks.findById(taskId).filter(t -> !t.isCancelled()).ifPresent(t -> {
            boolean wasPending = t.getStatus() == PENDING;
            t.markPaid();
            if (wasPending && t.getStatus() == PROCESSING) {
                notifier.toTeam(t.getHospitalId(), Module.PHARMACY, 2, NotificationType.PHARMACY,
                        "Prescription %s is paid and ready to dispense".formatted(t.getId()),
                        NotificationLink.pharmacyTask(t.getId()), false);
            }
        });
    }

    /** Finance cancelled the bill (it had no payments, so nothing was dispensed). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void billCancelled(String taskId, String reason, Instant at) {
        tasks.findById(taskId).filter(t -> !t.isCancelled()).ifPresent(t -> {
            t.cancel(currentUser.actor(), at, reason);
            audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Prescription cancelled", ENTITY, t.getId(),
                    List.of(new FieldChange("Reason", null, reason)));
        });
    }

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public PageResponse<PharmacyTaskRow> list(View view, String q, int page, int size) {
        currentUser.require(Module.PHARMACY, 1, "view prescriptions");
        Specification<PharmacyTask> spec = Specs.all(PharmacyTaskSpecs.inHospital(currentUser.hospitalId()),
                viewSpec(view), PharmacyTaskSpecs.matching(q));
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), sort(view));
        return rows(tasks.findAll(spec, pageable), pageable);
    }

    @Transactional(readOnly = true)
    public PharmacyCounts counts() {
        currentUser.require(Module.PHARMACY, 1, "view prescriptions");
        var mine = PharmacyTaskSpecs.inHospital(currentUser.hospitalId());
        return new PharmacyCounts(
                tasks.count(Specs.all(mine, viewSpec(View.OPEN))),
                tasks.count(Specs.all(mine, viewSpec(View.PENDING))),
                tasks.count(Specs.all(mine, viewSpec(View.READY))),
                tasks.count(Specs.all(mine, viewSpec(View.AWAITING_DOCTOR))),
                tasks.count(Specs.all(mine, viewSpec(View.COMPLETED_TODAY))));
    }

    @Transactional(readOnly = true)
    public PharmacyTaskResponse get(String id) {
        AuthenticatedUser me = currentUser.get();
        return full(findVisible(id, me), me);
    }

    /** The profile's Prescriptions section (contract §5.8): consultation 3 or pharmacy 1. */
    @Transactional(readOnly = true)
    public PageResponse<PharmacyTaskRow> forPatient(String patientId, int page, int size) {
        AuthenticatedUser me = currentUser.get();
        if (level(me, Module.CONSULTATION) < 3 && level(me, Module.PHARMACY) < 1) {
            currentUser.require(Module.PHARMACY, 1, "view prescriptions");
        }
        patients.find(currentUser.hospitalId(), patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient", patientId));
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), NEWEST);
        return rows(tasks.findAll(Specs.all(PharmacyTaskSpecs.inHospital(currentUser.hospitalId()),
                PharmacyTaskSpecs.patient(patientId)), pageable), pageable);
    }

    /* ---------- Read-only, for Super Admins (contract §16.4). The caller checks access. ---------- */

    /** Every prescription of one patient, newest first, with no actions. */
    @Transactional(readOnly = true)
    public List<PharmacyTaskRow> readOnlyRows(String hospitalId, String patientId) {
        return rows(hospitalId, tasks.findAll(Specs.all(PharmacyTaskSpecs.inHospital(hospitalId),
                PharmacyTaskSpecs.patient(patientId)), NEWEST));
    }

    /** One prescription of this patient, with every action off. Empty when it isn't theirs. */
    @Transactional(readOnly = true)
    public Optional<PharmacyTaskResponse> readOnly(String patientId, String id) {
        return tasks.findById(id).filter(t -> t.getPatientId().equals(patientId)).map(t -> full(t, null));
    }

    /* ---------- Working a prescription ---------- */

    /** Bill fewer than prescribed: the patient already has some (story PH-01). */
    public PharmacyTaskResponse adjustBillQty(String id, int index, BillQtyInput in) {
        currentUser.require(Module.PHARMACY, 2, "adjust pharmacy bills");
        PharmacyTask t = lockOpen(id);
        PrescriptionItem item = item(t, index);
        String reason = in.reason() == null ? "" : in.reason().trim();
        if (reason.isEmpty()) throw FieldErrorsException.of("reason", "Give a reason for the change.");
        if (in.billQty() < item.dispensed()) throw new ConflictException("You can’t bill fewer than already dispensed.");
        if (in.billQty() > item.qty()) throw new ConflictException("You can’t bill more than was prescribed.");
        if (in.billQty() != item.billQty()) {
            billing.adjustLine(t.getBillId(), index, in.billQty(), reason);
            t.setItem(index, item.withBillQty(in.billQty()));
        }
        return full(t, currentUser.get());
    }

    /** Ask the prescribing doctor to approve a different drug. Only while the bill has no payments. */
    public PharmacyTaskResponse proposeSubstitute(String id, int index, SubstitutionInput in) {
        currentUser.require(Module.PHARMACY, 2, "propose substitutions");
        PharmacyTask t = lockOpen(id);
        PrescriptionItem item = item(t, index);
        String reason = in.reason() == null ? "" : in.reason().trim();
        Drug sub = in.drugId() == null || in.drugId().equals(item.drugId())
                ? null
                : drugs.findByIdAndHospitalId(in.drugId(), t.getHospitalId()).orElse(null);
        Map<String, String> errors = new LinkedHashMap<>();
        if (sub == null) errors.put("drugId", "Choose a different drug.");
        if (reason.isEmpty()) errors.put("reason", "Give a reason.");
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);
        if (item.subPending()) throw new ConflictException("This item already has a substitution waiting for the doctor.");
        if (bill(t).net() > 0) {
            throw new ConflictException(
                    "This bill already has payments, so the drug can’t be swapped here. Cancel and re-prescribe.");
        }
        t.setItem(index, item.withSub(new Substitution(sub.getId(), sub.getName(), reason, Substitution.PENDING,
                currentUser.actor(), calendar.now(), null, null)));
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Substitution proposed", ENTITY, t.getId(),
                List.of(new FieldChange(item.name(), item.name(), sub.getName())));
        notifier.toStaff(t.getHospitalId(), List.of(t.getDoctorId()), NotificationType.PHARMACY,
                "Pharmacy asks to substitute %s with %s for %s".formatted(item.name(), sub.getName(),
                        patients.card(t.getPatientId()).name()),
                NotificationLink.pharmacyTask(t.getId()), true);
        return full(t, currentUser.get());
    }

    /** The prescribing doctor approves or rejects. Approving swaps the drug on the item and the bill. */
    public PharmacyTaskResponse decideSubstitute(String id, int index, boolean approve) {
        currentUser.require(Module.CONSULTATION, 3, "approve prescription changes");
        AuthenticatedUser me = currentUser.get();
        PharmacyTask t = lockVisible(id, me);
        if (!me.id().equals(t.getDoctorId())) {
            throw new ForbiddenException("Only the prescribing doctor can answer this request.");
        }
        PrescriptionItem item = item(t, index);
        if (!item.subPending() || t.isCancelled()) {
            throw new ConflictException("There’s no substitution waiting on this item.");
        }
        Substitution decided = item.sub().decided(approve, currentUser.actor(), calendar.now());
        if (approve) {
            Drug d = drugs.findByIdAndHospitalId(decided.drugId(), t.getHospitalId())
                    .orElseThrow(() -> new ConflictException("The proposed drug is no longer on the drug list."));
            billing.replaceLine(t.getBillId(), index,
                    BillLine.drug(d.getName() + " × " + item.billQty(), item.billQty(), d.getPrice(), d.getId()),
                    "Substitution for %s, approved by prescriber".formatted(item.name()));
            t.setItem(index, item.swappedTo(d.getId(), d.getName(), decided));
        } else {
            t.setItem(index, item.withSub(decided));
        }
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(),
                approve ? "Substitution approved" : "Substitution rejected", ENTITY, t.getId(),
                List.of(new FieldChange(item.name(), item.name(), decided.name())));
        notifier.toStaff(t.getHospitalId(), List.of(decided.by().id()), NotificationType.PHARMACY,
                "%s: substitute for %s".formatted(approve ? "Approved" : "Rejected", patients.card(t.getPatientId()).name()),
                NotificationLink.pharmacyTask(t.getId()), false);
        return full(t, me);
    }

    /** Hand over drugs. Only once the bill is fully paid; stock goes down in the same transaction. */
    public PharmacyTaskResponse dispense(String id, Map<String, Integer> quantities) {
        currentUser.require(Module.PHARMACY, 2, "dispense drugs");
        PharmacyTask t = lockOpen(id);
        if (bill(t).status() != BillStatus.FULLY_PAID) {
            throw new ConflictException("Drugs can only be dispensed after the bill is fully paid.");
        }
        if (t.getItems().stream().anyMatch(PrescriptionItem::subPending)) {
            throw new ConflictException("Wait for the doctor to answer the substitution request.");
        }
        Map<Integer, Integer> wanted = new TreeMap<>();
        quantities.forEach((key, qty) -> {
            int index = index(key, t.getItems().size());
            if (qty == null || qty < 0) throw FieldErrorsException.of("quantities." + key, "Enter a quantity to dispense.");
            if (qty > 0) wanted.merge(index, qty, Integer::sum);
        });
        if (wanted.isEmpty()) throw FieldErrorsException.of("quantities", "Enter a quantity to dispense.");

        Map<String, Drug> stock = drugs.lock(t.getHospitalId(),
                        wanted.keySet().stream().map(i -> t.getItems().get(i).drugId()).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Drug::getId, Function.identity()));
        List<PrescriptionItem> after = new ArrayList<>(t.getItems());
        List<Dispensing.Line> lines = new ArrayList<>();
        wanted.forEach((index, qty) -> {
            PrescriptionItem item = after.get(index);
            Drug d = stock.get(item.drugId());
            if (qty > item.left()) {
                throw new ConflictException("Only %d of %s left to dispense.".formatted(item.left(), item.name()));
            }
            if (d == null || qty > d.getQty()) {
                throw new ConflictException("Only %d %s of %s in stock."
                        .formatted(d == null ? 0 : d.getQty(), d == null ? "" : d.getUnit(), item.name()));
            }
            boolean wasLow = d.low();
            d.take(qty);
            if (!wasLow && d.low()) {
                notifier.toTeam(t.getHospitalId(), Module.PHARMACY, 3, NotificationType.PHARMACY,
                        "%s is low: %d %s left".formatted(d.getName(), d.getQty(), d.getUnit()),
                        NotificationLink.inventory(), false);
            }
            after.set(index, item.withDispensed(qty));
            lines.add(new Dispensing.Line(item.name(), qty));
        });
        Instant now = calendar.now();
        t.dispensed(new Dispensing(now, currentUser.actor(), List.copyOf(lines)), after, now);
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Drugs dispensed", ENTITY, t.getId(),
                lines.stream().map(l -> new FieldChange(l.name(), null, l.qty())).toList());
        return full(t, currentUser.get());
    }

    /**
     * Call the prescription off before anything is handed over. An unpaid bill is cancelled; a paid
     * one gets a refund request for what was paid, for finance to approve.
     */
    public Cancelled cancel(String id, String rawReason) {
        currentUser.require(Module.PHARMACY, 2, "cancel prescriptions");
        PharmacyTask t = lockOpen(id);
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty()) throw FieldErrorsException.of("reason", "Give a reason.");
        if (!t.getDispensings().isEmpty()) throw new ConflictException("Some drugs were already dispensed.");
        // Cancel first, so the bill-cancelled event finds the task already done.
        t.cancel(currentUser.actor(), calendar.now(), reason);
        long refund = billing.serviceCancelled(t.getBillId(), "Prescription cancelled: " + reason);
        audit.recordForPatient(t.getHospitalId(), t.getPatientId(), "Prescription cancelled", ENTITY, t.getId(),
                List.of(new FieldChange("Reason", null, reason)));
        return new Cancelled(full(t, currentUser.get()), refund);
    }

    public static String cancelMessage(long refund) {
        return refund > 0
                ? "Cancelled. A refund of %s is waiting for finance approval.".formatted(naira(refund))
                : "Prescription cancelled.";
    }

    /* ---------- Helpers ---------- */

    private Specification<PharmacyTask> viewSpec(View view) {
        return switch (view) {
            case OPEN -> PharmacyTaskSpecs.status(OPEN);
            case PENDING -> PharmacyTaskSpecs.status(EnumSet.of(PENDING));
            case READY -> PharmacyTaskSpecs.status(EnumSet.of(PROCESSING, PARTIALLY_FULFILLED));
            case AWAITING_DOCTOR -> PharmacyTaskSpecs.status(EnumSet.of(AWAITING_DOCTOR));
            case COMPLETED_TODAY -> Specs.all(PharmacyTaskSpecs.status(EnumSet.of(COMPLETED)),
                    PharmacyTaskSpecs.completedSince(calendar.startOf(calendar.today())));
            case HISTORY -> PharmacyTaskSpecs.status(EnumSet.of(COMPLETED, CANCELLED));
        };
    }

    /** Work queues oldest first; finished work newest first. */
    private static Sort sort(View view) {
        return switch (view) {
            case OPEN, PENDING, READY, AWAITING_DOCTOR -> Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case COMPLETED_TODAY -> Sort.by(Sort.Order.desc("completedAt"), Sort.Order.desc("id"));
            case HISTORY -> NEWEST;
        };
    }

    /** Pharmacy staff see every prescription; a doctor (consultation 3) sees their own. */
    private static boolean visible(PharmacyTask t, AuthenticatedUser me) {
        return level(me, Module.PHARMACY) >= 1
                || (level(me, Module.CONSULTATION) >= 3 && me.id().equals(t.getDoctorId()));
    }

    private PharmacyTask findVisible(String id, AuthenticatedUser me) {
        if (level(me, Module.PHARMACY) < 1 && level(me, Module.CONSULTATION) < 3) {
            currentUser.require(Module.PHARMACY, 1, "view prescriptions");
        }
        return tasks.findByIdAndHospitalId(id, currentUser.hospitalId())
                .filter(t -> visible(t, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private PharmacyTask lockVisible(String id, AuthenticatedUser me) {
        return tasks.lock(id, currentUser.hospitalId())
                .filter(t -> visible(t, me))
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    /** Locked, and still open to changes. */
    private PharmacyTask lockOpen(String id) {
        PharmacyTask t = lockVisible(id, currentUser.get());
        if (t.isCancelled()) throw new ConflictException("This prescription was cancelled.");
        if (t.getStatus() == COMPLETED) throw new ConflictException("This prescription is already completed.");
        return t;
    }

    private static PrescriptionItem item(PharmacyTask t, int index) {
        if (index < 0 || index >= t.getItems().size()) throw new ResourceNotFoundException("Prescription item", index);
        return t.getItems().get(index);
    }

    private static int index(String key, int size) {
        try {
            int i = Integer.parseInt(key.trim());
            if (i >= 0 && i < size) return i;
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw FieldErrorsException.of("quantities." + key, "There’s no item " + key + " on this prescription.");
    }

    private BillTotals bill(PharmacyTask t) {
        return billing.totals(t.getHospitalId(), Set.of(t.getBillId())).get(t.getBillId());
    }

    PharmacyTaskResponse full(PharmacyTask t, AuthenticatedUser me) {
        Card p = patients.card(t.getPatientId());
        StaffRef doctor = staff.refs(Set.of(t.getDoctorId())).get(t.getDoctorId());
        Map<String, Drug> current = drugs.findByHospitalIdAndIdIn(t.getHospitalId(),
                        t.getItems().stream().map(PrescriptionItem::drugId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Drug::getId, Function.identity()));
        List<PharmacyTaskResponse.Item> items = t.getItems().stream()
                .map(i -> {
                    Drug d = current.get(i.drugId());
                    return new PharmacyTaskResponse.Item(i.drugId(), i.name(), i.dose(), i.freq(), i.duration(),
                            i.qty(), i.billQty(), i.dispensed(), d == null ? 0 : d.getQty(),
                            d == null ? "" : d.getUnit(), i.sub());
                })
                .toList();
        BillTotals bill = t.getBillId() == null ? null : bill(t);
        boolean open = !t.isCancelled() && t.getStatus() != COMPLETED;
        boolean worker = level(me, Module.PHARMACY) >= 2 && open;
        boolean unpaid = bill != null && bill.net() == 0;
        boolean anyPending = t.getItems().stream().anyMatch(PrescriptionItem::subPending);
        var can = new PharmacyTaskResponse.Can(
                worker,
                worker && unpaid,
                open && anyPending && level(me, Module.CONSULTATION) >= 3 && me.id().equals(t.getDoctorId()),
                worker && !anyPending && bill != null && bill.status() == BillStatus.FULLY_PAID,
                worker && t.getDispensings().isEmpty());
        var cancelled = t.isCancelled()
                ? new PharmacyTaskResponse.Cancellation(t.getCancelledBy().ref(), t.getCancelledAt(), t.getCancelReason())
                : null;
        return new PharmacyTaskResponse(t.getId(), t.getHospitalId(), PatientRef.of(p, calendar), t.getPatientId(),
                t.getConsultationId(), doctor, t.getDoctorId(), t.getStatus(), t.getCreatedAt(), t.getCompletedAt(),
                items, t.getDispensings(), t.getBillId(), bill, cancelled, can);
    }

    private PageResponse<PharmacyTaskRow> rows(Page<PharmacyTask> page, Pageable pageable) {
        return PageResponse.from(new PageImpl<>(rows(currentUser.hospitalId(), page.getContent()), pageable,
                page.getTotalElements()));
    }

    private List<PharmacyTaskRow> rows(String hospitalId, List<PharmacyTask> list) {
        if (list.isEmpty()) return List.of();
        Map<String, Card> cards = patients.cards(list.stream().map(PharmacyTask::getPatientId).toList());
        Map<String, StaffRef> doctors =
                staff.refs(list.stream().map(PharmacyTask::getDoctorId).collect(Collectors.toSet()));
        Map<String, BillTotals> bills = billing.totals(hospitalId,
                list.stream().map(PharmacyTask::getBillId).filter(Objects::nonNull).toList());
        return list.stream()
                .map(t -> {
                    BillTotals b = t.getBillId() == null ? null : bills.get(t.getBillId());
                    return new PharmacyTaskRow(t.getId(), t.getStatus(), t.getCreatedAt(), t.getCompletedAt(),
                            t.getConsultationId(), t.getBillId(), PatientRef.of(cards.get(t.getPatientId()), calendar),
                            doctors.get(t.getDoctorId()), t.getItems().stream().map(PrescriptionItem::name).toList(),
                            b == null ? 0 : b.total(), b == null ? null : b.status());
                })
                .toList();
    }

    /** 0 for no signed-in staff member: the read-only views for Super Admins offer no actions. */
    private static int level(AuthenticatedUser u, Module m) {
        return u == null ? 0 : u.level(m.label());
    }
}
