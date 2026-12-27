package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.auth.service.AccountEmailService;
import com.turontechnologies.tmedicals.modules.auth.service.SessionService;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.Account;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.UserRow;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.modules.staff.entity.RoleDepartment;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.repository.RoleRepository;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.UserKind;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The Users tab (contract §13.5): sign-in accounts, roles and account emails. All need settings 3. */
@Service
@RequiredArgsConstructor
@Transactional
public class UserAccountService {

    private static final String ENTITY = "User";

    private final StaffRepository staff;
    private final RoleRepository roles;
    private final CurrentUser currentUser;
    private final StaffService staffService;
    private final SessionService sessions;
    private final AccountEmailService accountEmails;
    private final HospitalLookup hospitals;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<UserRow> list(String q, String status, int page, int size) {
        currentUser.require(Module.SETTINGS, 3, "manage user accounts");
        String hospitalId = currentUser.hospitalId();
        AccountStatus shown = status == null || status.isBlank() ? null
                : Arrays.stream(AccountStatus.values()).filter(v -> v.label().equalsIgnoreCase(status.trim()))
                        .findFirst().orElseThrow(() -> new BadRequestException("Choose Active, Invited or Disabled."));
        Specification<Staff> spec = Specs.all(
                (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId),
                q == null || q.isBlank() ? null : (root, query, cb) -> {
                    String like = Specs.like(q.trim().toLowerCase(Locale.ROOT));
                    return cb.or(cb.like(cb.lower(root.get("name")), like, '!'),
                            cb.like(cb.lower(root.get("id")), like, '!'), cb.like(root.get("email"), like, '!'));
                },
                shown == null ? null : (root, query, cb) -> switch (shown) {
                    // A suspended person shows as Disabled whatever their account says.
                    case DISABLED -> cb.or(cb.equal(root.get("accountStatus"), AccountStatus.DISABLED),
                            cb.equal(root.get("status"), StaffStatus.SUSPENDED));
                    default -> cb.and(cb.equal(root.get("accountStatus"), shown),
                            cb.equal(root.get("status"), StaffStatus.ACTIVE));
                });
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by("name").ascending().and(Sort.by("id").ascending()));
        return PageResponse.from(staff.findAll(spec, pageable).map(s -> new UserRow(s.getId(), s.getName(),
                s.getEmail(), s.getPhoto(), new StaffResponse.RoleRef(s.getRole().getId(), s.getRole().getName()),
                new Account(s.shownAccountStatus(), s.getLastSignIn()))));
    }

    public StaffResponse setRole(String id, String roleId) {
        currentUser.require(Module.SETTINGS, 3, "manage user accounts");
        Staff s = find(id);
        AuthenticatedUser me = currentUser.get();
        if (s.getRole().isLocked() && !me.fullAccess())
            throw new ForbiddenException("Only a Global Admin can change a Global Admin’s role.");
        Role next = roles.findByIdAndHospitalId(roleId == null ? "" : roleId.trim(), s.getHospitalId())
                .orElseThrow(() -> FieldErrorsException.of("roleId", "Choose a role."));
        if (next.getId().equals(s.getRole().getId())) return staffService.response(s);
        if (s.getId().equals(me.id())) throw new ConflictException("You can’t change your own role.");
        if (next.isLocked() && !me.fullAccess())
            throw new ForbiddenException("Only a Global Admin can give someone the Global Admin role.");
        String before = s.getRole().getName();
        s.assignRole(next, Set.of(RoleDepartment.of(next)));
        audit.record(s.getHospitalId(), "Staff updated", StaffService.ENTITY, s.getId(),
                List.of(new FieldChange("Role", before, next.getName())));
        return staffService.response(s);
    }

    public StaffResponse setAccount(String id, String status) {
        currentUser.require(Module.SETTINGS, 3, "manage user accounts");
        boolean disable;
        if ("Disabled".equals(status)) disable = true;
        else if ("Active".equals(status)) disable = false;
        else throw FieldErrorsException.of("status", "Choose Active or Disabled.");
        Staff s = find(id);
        AuthenticatedUser me = currentUser.get();
        if (disable && s.getId().equals(me.id())) throw new ConflictException("You can’t disable your own account.");
        if (s.getRole().isLocked() && !me.fullAccess())
            throw new ForbiddenException("Only a Global Admin can change a Global Admin’s account.");
        AccountStatus before = s.getAccountStatus();
        if (disable == (before == AccountStatus.DISABLED)) return staffService.response(s);
        if (disable) s.disableAccount();
        else s.enableAccount();
        audit.record(s.getHospitalId(), disable ? "Account disabled" : "Account enabled", ENTITY, s.getId(),
                List.of(new FieldChange("Account", before.label(), s.getAccountStatus().label())));
        if (disable) {
            // Flushes and clears the persistence context, so this goes last and the record is read again.
            sessions.endAll(UserKind.STAFF, s.getId());
            return staffService.response(find(id));
        }
        return staffService.response(s);
    }

    /** Returns the toast text. */
    public String resendInvite(String id) {
        currentUser.require(Module.SETTINGS, 3, "manage user accounts");
        Staff s = find(id);
        usable(s);
        if (s.hasPassword())
            throw new ConflictException("This person has already accepted their invite. Send a password reset instead.");
        accountEmails.sendInvite(UserKind.STAFF, s.getId(), s.getName(), s.getEmail(),
                "Your T-Medical account at " + hospitals.summary(s.getHospitalId()).name());
        audit.record(s.getHospitalId(), "Invite resent", ENTITY, s.getId(), List.of());
        return "Invite sent to %s.".formatted(s.getEmail());
    }

    /** Returns the toast text. */
    public String sendPasswordReset(String id) {
        currentUser.require(Module.SETTINGS, 3, "manage user accounts");
        Staff s = find(id);
        usable(s);
        if (!s.hasPassword())
            throw new ConflictException("This person hasn’t accepted their invite yet. Resend the invite instead.");
        accountEmails.sendPasswordReset(UserKind.STAFF, s.getId(), s.getName(), s.getEmail());
        audit.record(s.getHospitalId(), "Password reset sent", ENTITY, s.getId(), List.of());
        return "Password reset link sent to %s.".formatted(s.getEmail());
    }

    private static void usable(Staff s) {
        if (s.getStatus() == StaffStatus.SUSPENDED)
            throw new ConflictException("This person is suspended. Reactivate them first.");
        if (s.getAccountStatus() == AccountStatus.DISABLED)
            throw new ConflictException("This account is disabled. Enable it first.");
    }

    private Staff find(String id) {
        return staff.findByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Staff member", id));
    }
}
