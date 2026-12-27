package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.auth.service.AccountEmailService;
import com.turontechnologies.tmedicals.modules.auth.service.SessionService;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffNokInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffPatch;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffStatusInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.modules.staff.entity.RoleDepartment;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffNok;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.event.StaffSuspended;
import com.turontechnologies.tmedicals.modules.staff.repository.RoleRepository;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.UserKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Staff management (contract §11.1–11.6, 11.8). Rules follow {@code saveStaff} in core.ts. */
@Service
@RequiredArgsConstructor
@Transactional
public class StaffService {

    static final String ENTITY = "Staff";

    private final StaffRepository staff;
    private final RoleRepository roles;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final HospitalLookup hospitals;
    private final AccountDirectory accounts;
    private final AccountEmailService accountEmails;
    private final SessionService sessions;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final HospitalCalendar calendar;
    private final List<StaffWorkSource> workSources;

    public record EmailAvailable(boolean available) {}

    /** The created person, and the toast text ("Kemi Ade added. An invite was sent to kemi@hsh.ng."). */
    public record Created(StaffResponse staff, String message) {}

    /* ---------- §11.1–11.2 ---------- */

    @Transactional(readOnly = true)
    public PageResponse<StaffResponse> list(String q, String roleId, String department, String status, int page,
            int size) {
        currentUser.require(Module.STAFF, 1, "view staff");
        String hospitalId = currentUser.hospitalId();
        Department dept = blank(department) ? null : department(department);
        StaffStatus st = blank(status) ? null : status(status);
        Specification<Staff> spec = Specs.all(
                (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId),
                blank(q) ? null : (root, query, cb) -> {
                    String like = Specs.like(q.trim().toLowerCase(Locale.ROOT));
                    return cb.or(cb.like(cb.lower(root.get("name")), like, '!'),
                            cb.like(cb.lower(root.get("id")), like, '!'), cb.like(root.get("email"), like, '!'));
                },
                blank(roleId) ? null : (root, query, cb) -> cb.equal(root.get("role").get("id"), roleId.trim()),
                dept == null ? null : (root, query, cb) -> cb.isMember(dept, root.get("departments")),
                st == null ? null : (root, query, cb) -> cb.equal(root.get("status"), st));
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by("name").ascending().and(Sort.by("id").ascending()));
        AuthenticatedUser me = currentUser.get();
        return PageResponse.from(staff.findAll(spec, pageable).map(s -> StaffResponse.of(s, can(s, me), false)));
    }

    @Transactional(readOnly = true)
    public StaffResponse get(String id) {
        currentUser.require(Module.STAFF, 1, "view staff");
        return view(find(id));
    }

    @Transactional(readOnly = true)
    public EmailAvailable emailAvailable(String email) {
        currentUser.require(Module.STAFF, 2, "add or edit staff");
        return new EmailAvailable(!blank(email) && !accounts.emailInUse(email.trim().toLowerCase(Locale.ROOT)));
    }

    /* ---------- §11.3 ---------- */

    public Created create(StaffInput in) {
        currentUser.require(Module.STAFF, 2, "add or edit staff");
        String hospitalId = currentUser.hospitalId();
        Role role = role(hospitalId, in.roleId());
        String email = in.email().trim().toLowerCase(Locale.ROOT);
        if (accounts.emailInUse(email)) throw new ConflictException("Someone already uses that email.");
        var hospital = hospitals.summary(hospitalId);
        Staff s = new Staff(ids.nextStaffId(hospitalId, hospital.code()), hospitalId, in.name().trim(),
                in.title().trim(), role, Set.of(RoleDepartment.of(role)), email, in.phone().trim(), in.employedAt());
        s.setSex(in.sex());
        s.setDob(in.dob());
        s.setLicence(trimOrEmpty(in.licence()));
        s.setAddress(blankToNull(in.address()));
        s.setPhoto(blankToNull(in.photo()));
        s.setNok(nok(in.nok()));
        staff.save(s);
        accountEmails.sendInvite(UserKind.STAFF, s.getId(), s.getName(), s.getEmail(),
                "Your T-Medical account at " + hospital.name());
        audit.record(hospitalId, "Staff added", ENTITY, s.getId(),
                List.of(new FieldChange("Role", null, role.getName())));
        return new Created(view(s), "%s added. An invite was sent to %s.".formatted(s.getName(), s.getEmail()));
    }

    /* ---------- §11.4 ---------- */

    public StaffResponse update(String id, StaffPatch in) {
        currentUser.require(Module.STAFF, 2, "add or edit staff");
        Staff s = find(id);
        AuthenticatedUser me = currentUser.get();
        guardGlobalAdmin(s, me, "Only a Global Admin can edit a Global Admin.");

        Map<String, String> missing = new java.util.LinkedHashMap<>();
        required(in, "name", in.getName(), "Enter the staff member’s name.", missing);
        required(in, "title", in.getTitle(), "Enter a job title.", missing);
        required(in, "email", in.getEmail(), "Check the email address.", missing);
        required(in, "phone", in.getPhone(), "Enter a phone number.", missing);
        required(in, "sex", in.getSex(), "Choose sex.", missing);
        required(in, "employedAt", in.getEmployedAt(), "Enter the employment date.", missing);
        required(in, "roleId", in.getRoleId(), "Choose a role.", missing);
        if (!missing.isEmpty()) throw new FieldErrorsException(missing);

        List<FieldChange> changes = new ArrayList<>();
        if (in.has("name")) set(changes, "Name", s.getName(), in.getName().trim(), s::setName);
        if (in.has("title")) set(changes, "Title", s.getTitle(), in.getTitle().trim(), s::setTitle);
        if (in.has("email")) {
            String email = in.getEmail().trim().toLowerCase(Locale.ROOT);
            if (!email.equals(s.getEmail()) && accounts.emailInUse(email))
                throw new ConflictException("Someone already uses that email.");
            set(changes, "Email", s.getEmail(), email, s::setEmail);
        }
        if (in.has("phone")) set(changes, "Phone", s.getPhone(), in.getPhone().trim(), s::setPhone);
        if (in.has("sex")) set(changes, "Sex", s.getSex(), in.getSex(), s::setSex);
        if (in.has("dob")) set(changes, "Date of birth", s.getDob(), in.getDob(), s::setDob);
        if (in.has("employedAt")) set(changes, "Employed", s.getEmployedAt(), in.getEmployedAt(), s::setEmployedAt);
        if (in.has("licence")) set(changes, "Licence", s.getLicence(), trimOrEmpty(in.getLicence()), s::setLicence);
        if (in.has("address")) set(changes, "Address", s.getAddress(), blankToNull(in.getAddress()), s::setAddress);
        if (in.has("photo")) {
            String next = blankToNull(in.getPhoto());
            if (!Objects.equals(s.getPhoto(), next)) {
                changes.add(new FieldChange("Photo", null, next == null ? "removed" : "changed"));
                s.setPhoto(next);
            }
        }
        if (in.has("nok")) {
            StaffNok next = nok(in.getNok());
            if (!Objects.equals(s.getNok(), next)) {
                changes.add(new FieldChange("Next of kin", s.getNok() == null ? null : s.getNok().name(),
                        next == null ? null : next.name()));
                s.setNok(next);
            }
        }
        if (in.has("roleId") && !in.getRoleId().trim().equals(s.getRole().getId())) {
            if (s.getId().equals(me.id())) throw new ConflictException("You can’t change your own role.");
            Role next = role(s.getHospitalId(), in.getRoleId());
            changes.add(new FieldChange("Role", s.getRole().getName(), next.getName()));
            s.assignRole(next, Set.of(RoleDepartment.of(next)));
        }
        if (!changes.isEmpty()) audit.record(s.getHospitalId(), "Staff updated", ENTITY, s.getId(), changes);
        return view(s);
    }

    /* ---------- §11.5 ---------- */

    public StaffResponse setStatus(String id, StaffStatusInput in) {
        currentUser.require(Module.STAFF, 2, "suspend or reactivate staff");
        StaffStatus next = in == null || blank(in.status())
                ? null
                : Arrays.stream(StaffStatus.values()).filter(v -> v.label().equals(in.status().trim())).findFirst()
                        .orElse(null);
        if (next == null) throw FieldErrorsException.of("status", "Choose Active or Suspended.");
        Staff s = find(id);
        AuthenticatedUser me = currentUser.get();
        if (next == StaffStatus.SUSPENDED && s.getId().equals(me.id()))
            throw new ConflictException("You can’t suspend yourself.");
        guardGlobalAdmin(s, me, "Only a Global Admin can suspend or reactivate a Global Admin.");
        if (s.getStatus() == next) return view(s);
        StaffStatus before = s.getStatus();
        if (next == StaffStatus.SUSPENDED) {
            s.suspend();
            events.publishEvent(new StaffSuspended(s.getHospitalId(), s.getId(), s.getName(), calendar.today()));
        } else {
            s.reactivate();
        }
        audit.record(s.getHospitalId(), next == StaffStatus.SUSPENDED ? "Staff suspended" : "Staff reactivated",
                ENTITY, s.getId(), List.of(new FieldChange("Status", before.label(), next.label())));
        if (next == StaffStatus.SUSPENDED) {
            // Flushes and clears the persistence context, so this goes last and the record is read again.
            sessions.endAll(UserKind.STAFF, s.getId());
            return view(find(id));
        }
        return view(s);
    }

    /* ---------- §11.6, §11.8 ---------- */

    @Transactional(readOnly = true)
    public StaffWork work(String id, int page, int size) {
        currentUser.require(Module.STAFF, 1, "view staff");
        Staff s = find(id);
        Map<Module, Integer> perms = s.getRole().getPerms();
        Set<Department> depts = Set.copyOf(s.getDepartments());
        return workSources.stream().sorted(Comparator.comparingInt(StaffWorkSource::order))
                .filter(w -> w.covers(perms, depts)).findFirst().orElseThrow()
                .work(s.getHospitalId(), s.getId(), Math.max(page, 0), Math.clamp(size, 1, 100));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEntryResponse> activity(String id, int page, int size) {
        currentUser.require(Module.STAFF, 1, "view staff");
        Staff s = find(id);
        return PageResponse.from(audit.byActor(s.getHospitalId(), s.getId(), Math.max(page, 0),
                Math.clamp(size, 1, 100)));
    }

    /* ---------- Helpers ---------- */

    /** The full record with {@code can} for the signed-in person, for other staff-module services. */
    StaffResponse response(Staff s) {
        return view(s);
    }

    private StaffResponse view(Staff s) {
        return StaffResponse.of(s, can(s, currentUser.get()), true);
    }

    private StaffResponse.Can can(Staff s, AuthenticatedUser me) {
        boolean edit = me.level(Module.STAFF.label()) >= 2 && (!s.getRole().isLocked() || me.fullAccess());
        return new StaffResponse.Can(edit, edit && !s.getId().equals(me.id()));
    }

    /** Only a Global Admin can change a Global Admin, so no one can take over an admin's account. */
    private static void guardGlobalAdmin(Staff s, AuthenticatedUser me, String message) {
        if (s.getRole().isLocked() && !me.fullAccess()) throw new ForbiddenException(message);
    }

    private Staff find(String id) {
        return staff.findByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Staff member", id));
    }

    private Role role(String hospitalId, String roleId) {
        Role role = roles.findByIdAndHospitalId(roleId == null ? "" : roleId.trim(), hospitalId)
                .orElseThrow(() -> FieldErrorsException.of("roleId", "Choose a role."));
        if (role.isLocked() && !currentUser.get().fullAccess())
            throw new ForbiddenException("Only a Global Admin can give someone the Global Admin role.");
        return role;
    }

    private static StaffNok nok(StaffNokInput n) {
        if (n == null) return null;
        return new StaffNok(n.name().trim(), trimOrEmpty(n.relationship()), n.phone().trim(),
                trimOrEmpty(n.email()).toLowerCase(Locale.ROOT), trimOrEmpty(n.address()));
    }

    private static Department department(String text) {
        return Arrays.stream(Department.values()).filter(d -> d.label().equalsIgnoreCase(text.trim()))
                .findFirst().orElseThrow(() -> new BadRequestException("Choose a department from the list."));
    }

    private static StaffStatus status(String text) {
        return Arrays.stream(StaffStatus.values()).filter(v -> v.label().equalsIgnoreCase(text.trim()))
                .findFirst().orElseThrow(() -> new BadRequestException("Choose Active or Suspended."));
    }

    private static void required(StaffPatch in, String field, Object value, String message, Map<String, String> out) {
        if (in.has(field) && (value == null || (value instanceof String t && t.isBlank()))) out.put(field, message);
    }

    private static <T> void set(List<FieldChange> changes, String field, T from, T to, Consumer<T> setter) {
        if (Objects.equals(from, to)) return;
        changes.add(new FieldChange(field, from, to));
        setter.accept(to);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return blank(s) ? null : s.trim();
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
