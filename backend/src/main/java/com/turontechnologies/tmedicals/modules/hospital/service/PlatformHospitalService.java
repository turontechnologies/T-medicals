package com.turontechnologies.tmedicals.modules.hospital.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.fees.service.FeesService;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalInput;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalPatch;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalResponse;
import com.turontechnologies.tmedicals.modules.hospital.entity.AdminContact;
import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import com.turontechnologies.tmedicals.modules.hospital.mapper.HospitalMapper;
import com.turontechnologies.tmedicals.modules.hospital.repository.HospitalRepository;
import com.turontechnologies.tmedicals.modules.staff.service.StaffProvisioningService;
import com.turontechnologies.tmedicals.modules.staff.service.StaffProvisioningService.NewAdmin;
import com.turontechnologies.tmedicals.modules.staff.service.StaffProvisioningService.NewHospital;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** What T-Medical admins do with hospitals: onboard, edit, activate and suspend. */
@Service
@RequiredArgsConstructor
@Transactional
public class PlatformHospitalService {

    private static final String ENTITY = "Hospital";

    private final HospitalRepository hospitals;
    private final StaffProvisioningService staffProvisioning;
    private final FeesService fees;
    private final AccountDirectory accounts;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final Clock clock;
    private final com.turontechnologies.tmedicals.modules.platform.service.PlatformSettingsService platformSettings;
    private final com.turontechnologies.tmedicals.modules.patients.service.PlatformPatients patientCounts;
    private final com.turontechnologies.tmedicals.modules.consultations.service.ConsultationStats consultationStats;
    private final com.turontechnologies.tmedicals.modules.billing.service.PlatformRevenue revenue;
    private final com.turontechnologies.tmedicals.common.time.HospitalCalendar calendar;

    @Transactional(readOnly = true)
    public PageResponse<HospitalResponse> list(String q, HospitalStatus status, Pageable pageable) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 1, "view hospitals");
        Page<Hospital> page = hospitals.search(likePattern(q), status, pageable);
        var stats = stats(page.map(Hospital::getId).toList());
        // The list doesn't show admin accounts, so it skips looking them up
        return PageResponse.from(page.map(h -> HospitalMapper.toResponse(h, stats.get(h.getId()), Map.of())));
    }

    @Transactional(readOnly = true)
    public HospitalResponse get(String id) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 1, "view hospitals");
        return toResponse(find(id));
    }

    /** The hospital starts Pending. Nobody is emailed until it is activated. */
    public HospitalResponse onboard(HospitalInput in) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 2, "onboard hospitals");
        String code = in.code().trim().toUpperCase(Locale.ROOT);
        if (hospitals.existsByCode(code)) {
            throw new ConflictException("The code %s is already used by another hospital.".formatted(code));
        }
        List<AdminContact> admins = in.admins().stream()
                .map(a -> new AdminContact(
                        a.name().trim(), email(a.email()), trimmed(a.phone()),
                        StringUtils.hasText(a.title()) ? a.title().trim() : "Hospital Administrator"))
                .toList();
        requireUsableEmails(admins);

        Hospital h = new Hospital(ids.next(IdSequence.HOSPITAL), code, admins);
        h.setName(in.name().trim());
        h.setType(in.type().trim());
        h.setReg(in.reg().trim());
        h.setBeds(in.beds() == null ? 0 : in.beds());
        h.setEmail(email(in.email()));
        h.setPhone(in.phone().trim());
        h.setWebsite(trimmed(in.website()));
        h.setAddress(in.address().trim());
        h.setCity(in.city().trim());
        h.setState(in.state().trim());
        h.setCurrency(in.currency() == null ? platformSettings.defaultCurrency() : in.currency());
        h.setLogo(StringUtils.hasText(in.logo()) ? in.logo() : null);
        hospitals.saveAndFlush(h);
        audit.record(h.getId(), "Hospital onboarded", ENTITY, h.getId(), List.of());
        return toResponse(h);
    }

    public HospitalResponse update(String id, HospitalPatch in) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 2, "edit hospital details");
        Hospital h = find(id);
        if (in.code() != null && !in.code().trim().equalsIgnoreCase(h.getCode())) {
            throw new ConflictException("The hospital code can’t change. It’s part of every patient ID.");
        }
        List<FieldChange> changes = HospitalDetails.apply(h, in);
        if (!changes.isEmpty()) audit.record(id, "Hospital details updated", ENTITY, id, changes);
        return toResponse(h);
    }

    /** First activation also creates the roles, price list and admin accounts, and emails the admins. */
    public HospitalResponse changeStatus(String id, HospitalStatus to) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 3, "activate or suspend hospitals");
        if (to == HospitalStatus.PENDING) throw new BadRequestException("A hospital can’t go back to Pending.");
        Hospital h = find(id);
        HospitalStatus from = h.getStatus();
        if (from == to) return toResponse(h);
        if (from == HospitalStatus.PENDING && to == HospitalStatus.SUSPENDED) {
            throw new ConflictException("Activate this hospital before suspending it.");
        }

        boolean firstActivation = h.getActivatedAt() == null;
        if (firstActivation) requireUsableEmails(h.getAdmins());
        h.changeStatus(to, clock.instant());
        // Flush now: if someone else activated it at the same moment, stop before inviting anyone
        hospitals.saveAndFlush(h);
        if (firstActivation) {
            fees.createDefaults(id);
            staffProvisioning.provision(
                    new NewHospital(id, h.getCode(), h.getName()),
                    h.getAdmins().stream()
                            .map(a -> new NewAdmin(a.name(), a.email(), a.phone(), a.title()))
                            .toList());
        }
        audit.record(
                id, to == HospitalStatus.ACTIVE ? "Hospital activated" : "Hospital suspended", ENTITY, id,
                List.of(new FieldChange("Status", from, to)));
        return toResponse(h);
    }

    /** An email signs in to exactly one account, so it can't be shared or reused. */
    private void requireUsableEmails(List<AdminContact> admins) {
        Set<String> seen = new HashSet<>();
        for (AdminContact a : admins) {
            if (!seen.add(a.email())) throw new BadRequestException("Each admin needs a different email.");
            if (accounts.emailInUse(a.email())) {
                throw new ConflictException("%s already has a T-Medical account.".formatted(a.email()));
            }
        }
    }

    private Hospital find(String id) {
        return hospitals.findById(id).orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private HospitalResponse toResponse(Hospital h) {
        var accounts = staffProvisioning.accountStatuses(
                h.getId(), h.getAdmins().stream().map(AdminContact::email).toList());
        return HospitalMapper.toResponse(h, stats(List.of(h.getId())).get(h.getId()), accounts);
    }

    /** One grouped query per figure for the whole page, so the list stays cheap however many hospitals it shows. */
    private Map<String, HospitalResponse.Stats> stats(List<String> ids) {
        var staff = staffProvisioning.countByHospital(ids);
        var patients = patientCounts.countByHospital(ids);
        var completed = consultationStats.completedByHospital(ids);
        var month = revenue.monthByHospital(ids, calendar.startOf(calendar.today().withDayOfMonth(1)));
        Map<String, HospitalResponse.Stats> out = new java.util.HashMap<>();
        for (String id : ids) {
            var m = month.get(id);
            out.put(id, new HospitalResponse.Stats(staff.getOrDefault(id, 0L), patients.getOrDefault(id, 0L),
                    completed.getOrDefault(id, 0L), m == null ? 0 : m.collected(), m == null ? 0 : m.commission()));
        }
        return out;
    }

    private static String likePattern(String q) {
        if (!StringUtils.hasText(q)) return "%";
        String escaped = q.trim().toLowerCase(Locale.ROOT).replaceAll("[!%_\\[]", "!$0");
        return "%" + escaped + "%";
    }

    private static String email(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }

    /* ---------- For the platform dashboard (contract §16.1); the caller checks access ---------- */

    @Transactional(readOnly = true)
    public Map<HospitalStatus, Long> statusCounts() {
        Map<HospitalStatus, Long> counts = new java.util.EnumMap<>(HospitalStatus.class);
        for (HospitalStatus s : HospitalStatus.values()) counts.put(s, 0L);
        hospitals.statusCounts().forEach(c -> counts.put(c.getStatus(), c.getTotal()));
        return counts;
    }

    /** Hospitals waiting for activation, oldest first. */
    @Transactional(readOnly = true)
    public List<Hospital> pending() {
        return hospitals.findByStatus(HospitalStatus.PENDING, org.springframework.data.domain.Sort.by("createdAt", "id"));
    }

    /** The first rows of the hospitals list (§16.2), in its order. */
    @Transactional(readOnly = true)
    public List<HospitalResponse> firstRows(int size) {
        Page<Hospital> page = hospitals.search("%", null,
                org.springframework.data.domain.PageRequest.of(0, size, org.springframework.data.domain.Sort.by("name", "id")));
        var stats = stats(page.map(Hospital::getId).toList());
        return page.map(h -> HospitalMapper.toResponse(h, stats.get(h.getId()), Map.of())).getContent();
    }

    @Transactional(readOnly = true)
    public List<Hospital> all() {
        return hospitals.findAll(org.springframework.data.domain.Sort.by("name", "id"));
    }

    /** 404 unless the hospital exists. No permission check: the caller decides. */
    @Transactional(readOnly = true)
    public void requireExists(String id) {
        if (!hospitals.existsById(id)) throw new ResourceNotFoundException(ENTITY, id);
    }
}
