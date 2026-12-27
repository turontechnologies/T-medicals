package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.entity.Actor;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.service.BillViews;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.fees.service.FeesService;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.dto.HmoInput;
import com.turontechnologies.tmedicals.modules.patients.dto.NokInput;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientInput;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientPatch;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientResponse;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRow;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientView;
import com.turontechnologies.tmedicals.modules.patients.dto.RegisteredPatient;
import com.turontechnologies.tmedicals.modules.patients.dto.StatusInput;
import com.turontechnologies.tmedicals.modules.patients.entity.Hmo;
import com.turontechnologies.tmedicals.modules.patients.entity.NextOfKin;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientSpecs;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Patients of the signed-in hospital (contract §5). */
@Service
@RequiredArgsConstructor
@Transactional
public class PatientService {

    private static final String ENTITY = "Patient";

    private final PatientRepository patients;
    private final BillingService billing;
    private final BillViews billViews;
    private final FeesService fees;
    private final HospitalLookup hospitals;
    private final IdGenerator ids;
    private final AuditService audit;
    private final AuditEntryRepository auditEntries;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final JsonMapper json;
    private final List<PatientHistorySource> historySources;

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public PageResponse<PatientRow> list(String q, PatientStatus status, String sex, Pageable pageable) {
        currentUser.require(Module.PATIENTS, 1, "view patients");
        Page<Patient> page = patients.findAll(
                Specs.all(PatientSpecs.inHospital(currentUser.hospitalId()), PatientSpecs.matching(q),
                        PatientSpecs.status(status), PatientSpecs.sex(sex)),
                pageable);
        Map<String, Long> balances = billing.balances(currentUser.hospitalId(), page.getContent().stream()
                .map(Patient::getRegistrationBillId)
                .filter(Objects::nonNull)
                .toList());
        List<PatientRow> rows = page.getContent().stream()
                .map(p -> new PatientRow(p.getId(), p.getName(), p.getSex(), p.getDob(), p.getPhone(), p.getPhoto(),
                        p.getStatus(), p.getRegistrationBillId(), calendar.age(p.getDob()), p.getHmo(),
                        p.getLastVisitAt(), p.getAllergies(),
                        p.getRegistrationBillId() == null ? 0 : balances.getOrDefault(p.getRegistrationBillId(), 0L)))
                .toList();
        return PageResponse.from(new PageImpl<>(rows, pageable, page.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public PatientView get(String id) {
        currentUser.require(Module.PATIENTS, 1, "view patients");
        Patient p = find(id);
        return new PatientView(view(p), can(currentUser.get(), p));
    }

    @Transactional(readOnly = true)
    public List<HistoryEvent> history(String id) {
        currentUser.require(Module.PATIENTS, 1, "view patients");
        Patient p = find(id);
        List<HistoryEvent> events = new ArrayList<>();
        if (p.getRegisteredAt() != null) {
            events.add(new HistoryEvent(p.getRegisteredAt(), "registration", "Registered", p.getCreatedBy().ref(),
                    p.getRegistrationBillId() == null ? null : new HistoryEvent.Ref("bill", p.getRegistrationBillId())));
        }
        PatientView.Can can = can(currentUser.get(), p);
        for (PatientHistorySource source : historySources) {
            source.events(p.getHospitalId(), p.getId()).stream().filter(e -> visible(e, can)).forEach(events::add);
        }
        events.sort((a, b) -> b.at().compareTo(a.at()));
        return events;
    }

    /** A patient's record and every history event, for a Super Admin (contract §16.4). The caller checks access. */
    public record ReadOnlyRecord(String hospitalId, PatientResponse patient, List<HistoryEvent> history) {}

    @Transactional(readOnly = true)
    public java.util.Optional<ReadOnlyRecord> readOnly(String id) {
        return patients.findById(id).map(p -> {
            List<HistoryEvent> events = new ArrayList<>();
            if (p.getRegisteredAt() != null) {
                events.add(new HistoryEvent(p.getRegisteredAt(), "registration", "Registered", p.getCreatedBy().ref(),
                        p.getRegistrationBillId() == null ? null
                                : new HistoryEvent.Ref("bill", p.getRegistrationBillId())));
            }
            for (PatientHistorySource source : historySources) events.addAll(source.events(p.getHospitalId(), p.getId()));
            events.sort((a, b) -> b.at().compareTo(a.at()));
            return new ReadOnlyRecord(p.getHospitalId(), view(p), events);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<BillRow> bills(String id, Pageable pageable) {
        Patient p = find(id);
        if (!can(currentUser.get(), p).bills()) throw denied("view this patient’s bills");
        return billing.forPatient(p.getId(), pageable);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEntryResponse> activity(String id, Pageable pageable) {
        Patient p = find(id);
        if (!can(currentUser.get(), p).activity()) throw denied("view this patient’s activity");
        return PageResponse.from(auditEntries.findByHospitalIdAndPatientId(p.getHospitalId(), p.getId(), pageable)
                .map(e -> AuditEntryResponse.from(e, json)));
    }

    /* ---------- Registering ---------- */

    public RegisteredPatient register(PatientInput in) {
        currentUser.require(Module.PATIENTS, 2, "register patients");
        String hospitalId = currentUser.hospitalId();
        String name = in.name().trim();
        String digits = Patient.digits(in.phone());
        if (digits.length() < 7) throw FieldErrorsException.of("phone", "Enter a phone number.");
        patients.findDuplicate(hospitalId, digits, name.toLowerCase(Locale.ROOT)).ifPresent(existing -> {
            throw new ConflictException(
                    "A patient with this phone number and name is already registered (%s).".formatted(existing));
        });

        String code = hospitals.summary(hospitalId).code();
        Patient p = new Patient(ids.nextPatientId(hospitalId, code), hospitalId, Actor.of(currentUser.actor()));
        p.setName(name);
        p.setSex(in.sex());
        p.setDob(in.dob());
        p.setPhone(in.phone().trim());
        p.setEmail(clean(in.email()).toLowerCase(Locale.ROOT));
        p.setAddress(clean(in.address()));
        p.setPhoto(blankToNull(in.photo()));
        p.setBlood(blankToNull(in.blood()));
        p.setGenotype(blankToNull(in.genotype()));
        p.setAllergies(list(in.allergies()));
        p.setConditions(list(in.conditions()));
        p.setMedications(list(in.medications()));
        p.setHmo(hmo(in.hmo()));
        p.setNok(nok(in.nok()));
        patients.save(p);
        audit.recordForPatient(hospitalId, p.getId(), "Patient registered", ENTITY, p.getId(),
                List.of(new FieldChange("Name", null, p.getName())));

        Bill bill = billing.create(hospitalId, p.getId(), BillService.REGISTRATION, RefType.PATIENT, p.getId(),
                List.of(BillLine.of("Patient registration", 1, fees.registrationFee(hospitalId))));
        p.setRegistrationBillId(bill.getId());
        AuthenticatedUser me = currentUser.get();
        return new RegisteredPatient(view(p), billViews.full(bill, me));
    }

    /** Called when the registration bill is fully paid. Does nothing if it already happened. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void completeRegistration(String patientId, Instant at) {
        Patient p = patients.findById(patientId).orElseThrow();
        if (p.completeRegistration(at)) {
            audit.recordForPatient(p.getHospitalId(), p.getId(), "Registration completed", ENTITY, p.getId(),
                    List.of(new FieldChange("Status", PatientStatus.PENDING_PAYMENT.label(),
                            PatientStatus.ACTIVE.label())));
        }
    }

    /* ---------- Changing ---------- */

    public PatientResponse update(String id, PatientPatch in) {
        currentUser.require(Module.PATIENTS, 3, "edit patients");
        Patient p = find(id);
        List<FieldChange> changes = new ArrayList<>();
        Map<String, String> required = new LinkedHashMap<>();
        if (in.has("name") && in.getName() == null) required.put("name", "Enter the patient’s name.");
        if (in.has("sex") && in.getSex() == null) required.put("sex", "Choose sex.");
        if (in.has("dob") && in.getDob() == null) required.put("dob", "Enter a date of birth in the past.");
        if (in.has("phone") && (in.getPhone() == null || Patient.digits(in.getPhone()).length() < 7)) {
            required.put("phone", "Enter a phone number.");
        }
        if (!required.isEmpty()) throw new FieldErrorsException(required);

        if (in.has("name")) set(changes, "Name", p.getName(), in.getName().trim(), p::setName);
        if (in.has("sex")) set(changes, "Sex", p.getSex(), in.getSex(), p::setSex);
        if (in.has("dob")) set(changes, "Date of birth", p.getDob(), in.getDob(), p::setDob);
        if (in.has("phone")) set(changes, "Phone", p.getPhone(), in.getPhone().trim(), p::setPhone);
        if (in.has("email")) {
            set(changes, "Email", p.getEmail(), clean(in.getEmail()).toLowerCase(Locale.ROOT), p::setEmail);
        }
        if (in.has("address")) set(changes, "Address", p.getAddress(), clean(in.getAddress()), p::setAddress);
        if (in.has("blood")) set(changes, "Blood group", p.getBlood(), blankToNull(in.getBlood()), p::setBlood);
        if (in.has("genotype")) {
            set(changes, "Genotype", p.getGenotype(), blankToNull(in.getGenotype()), p::setGenotype);
        }
        if (in.has("allergies")) set(changes, "Allergies", p.getAllergies(), list(in.getAllergies()), p::setAllergies);
        if (in.has("conditions")) {
            set(changes, "Conditions", p.getConditions(), list(in.getConditions()), p::setConditions);
        }
        if (in.has("medications")) {
            set(changes, "Medications", p.getMedications(), list(in.getMedications()), p::setMedications);
        }
        if (in.has("hmo")) {
            Hmo next = hmo(in.getHmo());
            if (!Objects.equals(p.getHmo(), next)) {
                changes.add(new FieldChange("HMO", hmoText(p.getHmo()), hmoText(next)));
                p.setHmo(next);
            }
        }
        if (in.has("nok")) {
            NextOfKin next = nok(in.getNok());
            if (!Objects.equals(p.getNok(), next)) {
                changes.add(new FieldChange("Next of kin", p.getNok() == null ? null : p.getNok().name(),
                        next == null ? null : next.name()));
                p.setNok(next);
            }
        }
        if (in.has("photo")) {
            String next = blankToNull(in.getPhoto());
            if (!Objects.equals(p.getPhoto(), next)) {
                changes.add(new FieldChange("Photo", null, next == null ? "removed" : "changed"));
                p.setPhoto(next);
            }
        }
        if (in.has("name") || in.has("phone")) {
            patients.findDuplicate(p.getHospitalId(), p.getPhoneDigits(), p.getName().toLowerCase(Locale.ROOT))
                    .filter(other -> !other.equals(p.getId()))
                    .ifPresent(other -> {
                        throw new ConflictException(
                                "A patient with this phone number and name is already registered (%s)."
                                        .formatted(other));
                    });
        }
        if (!changes.isEmpty()) {
            audit.recordForPatient(p.getHospitalId(), p.getId(), "Patient updated", ENTITY, p.getId(), changes);
        }
        return view(p);
    }

    public PatientResponse setStatus(String id, StatusInput in) {
        currentUser.require(Module.PATIENTS, 3, "suspend or reactivate patients");
        Patient p = find(id);
        PatientStatus before = p.getStatus();
        switch (in.status()) {
            case SUSPENDED -> {
                String reason = clean(in.reason());
                if (reason.isEmpty()) throw FieldErrorsException.of("reason", "Give a reason.");
                if (before == PatientStatus.SUSPENDED) return view(p);
                p.suspend(reason);
                audit.recordForPatient(p.getHospitalId(), p.getId(), "Patient suspended", ENTITY, p.getId(),
                        List.of(new FieldChange("Status", before.label(), PatientStatus.SUSPENDED.label()),
                                new FieldChange("Reason", null, reason)));
            }
            case ACTIVE -> {
                if (before == PatientStatus.PENDING_PAYMENT) {
                    throw new ConflictException("Finish this patient’s registration payment first.");
                }
                if (before == PatientStatus.ACTIVE) return view(p);
                p.reactivate();
                audit.recordForPatient(p.getHospitalId(), p.getId(), "Patient reactivated", ENTITY, p.getId(),
                        List.of(new FieldChange("Status", before.label(), p.getStatus().label())));
            }
            case PENDING_PAYMENT -> throw FieldErrorsException.of("status", "Choose Active or Suspended.");
        }
        return view(p);
    }

    /* ---------- Helpers ---------- */

    private Patient find(String id) {
        return patients.findByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private PatientResponse view(Patient p) {
        return PatientResponse.from(p, calendar.age(p.getDob()));
    }

    static PatientView.Can can(AuthenticatedUser u, Patient p) {
        int patients = u.level(Module.PATIENTS.label());
        int consult = u.level(Module.CONSULTATION.label());
        int pharmacy = u.level(Module.PHARMACY.label());
        int lab = u.level(Module.LABORATORY.label());
        int finance = u.level(Module.FINANCE.label());
        return new PatientView.Can(
                patients >= 3, patients >= 3, consult >= 3, consult >= 3 || pharmacy >= 1, consult >= 3 || lab >= 1,
                finance >= 1 || patients >= 2, patients >= 3 || finance >= 3,
                patients >= 2 && p.getStatus() == PatientStatus.ACTIVE);
    }

    /** Each kind of event needs the profile section it belongs to (contract §5.6). */
    private static boolean visible(HistoryEvent e, PatientView.Can can) {
        return switch (e.kind()) {
            case "consultation" -> can.notes();
            case "prescription", "dispensing" -> can.prescriptions();
            case "lab-request", "lab-result" -> can.lab();
            default -> true;
        };
    }

    private static ForbiddenException denied(String what) {
        return new ForbiddenException("Your role can’t %s. Ask your hospital admin for access.".formatted(what));
    }

    private static <T> void set(List<FieldChange> changes, String field, T from, T to, Consumer<T> apply) {
        if (Objects.equals(from, to)) return;
        changes.add(new FieldChange(field, from, to));
        apply.accept(to);
    }

    private static Hmo hmo(HmoInput in) {
        return in == null ? null : new Hmo(in.provider().trim(), in.number().trim());
    }

    private static String hmoText(Hmo h) {
        return h == null ? null : h.provider() + " · " + h.number();
    }

    private static NextOfKin nok(NokInput in) {
        return in == null
                ? null
                : new NextOfKin(in.name().trim(), clean(in.relationship()), in.phone().trim(),
                        clean(in.email()).toLowerCase(Locale.ROOT), clean(in.address()));
    }

    private static List<String> list(List<String> in) {
        return in == null ? List.of() : in.stream().map(String::trim).distinct().toList();
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
