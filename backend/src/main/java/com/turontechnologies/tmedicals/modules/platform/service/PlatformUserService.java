package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.security.UserKind;
import com.turontechnologies.tmedicals.modules.auth.service.AccountEmailService;
import com.turontechnologies.tmedicals.modules.auth.service.SessionService;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserPatch;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserResponse;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The platform Users tab (contract §16.7, story SA-08). Rules follow {@code savePlatformUser} in core.ts. */
@Service
@RequiredArgsConstructor
@Transactional
public class PlatformUserService {

    static final String ENTITY = "Platform user";

    private final SuperAdminRepository admins;
    private final PlatformRoleService roles;
    private final AccountDirectory accounts;
    private final AccountEmailService accountEmails;
    private final SessionService sessions;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<PlatformUserResponse> list(String q, AccountStatus status, int page, int size) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 1, "view platform users");
        Specification<SuperAdmin> search = q == null || q.isBlank() ? null : (root, query, cb) -> {
            String like = Specs.like(q.trim().toLowerCase(Locale.ROOT));
            return cb.or(cb.like(cb.lower(root.get("name")), like, '!'), cb.like(root.get("email"), like, '!'));
        };
        Specification<SuperAdmin> withStatus = status == null ? null : (root, query, cb) -> cb.equal(root.get("status"), status);
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        return PageResponse.from(admins.findAll(Specs.all(search, withStatus), pageable).map(PlatformUserResponse::of));
    }

    public PlatformUserResponse create(PlatformUserInput in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform users");
        String email = in.email().trim().toLowerCase(Locale.ROOT);
        if (accounts.emailInUse(email)) throw new ConflictException("Someone already uses that email.");
        PlatformRole role = role(in.roleId());
        roles.withinMyAccess(role.getPerms());
        SuperAdmin a = admins.save(new SuperAdmin(ids.next(IdSequence.SUPER_ADMIN), in.name().trim(), email,
                in.phone() == null ? "" : in.phone().trim(), role));
        accountEmails.sendInvite(UserKind.SUPER, a.getId(), a.getName(), a.getEmail(),
                "You’ve been invited to T-Medical admin");
        audit.record(null, "Platform user invited", ENTITY, a.getId(),
                List.of(new FieldChange("Role", null, role.getName())));
        return PlatformUserResponse.of(a);
    }

    public PlatformUserResponse update(String id, PlatformUserPatch in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform users");
        SuperAdmin a = find(id);
        mayChange(a);
        if (in.email() != null && !in.email().trim().equalsIgnoreCase(a.getEmail())) {
            throw new ConflictException("The email can’t change. It’s what they sign in with.");
        }
        List<FieldChange> changes = new ArrayList<>();
        String name = in.name() == null ? a.getName() : in.name().trim();
        String phone = in.phone() == null ? a.getPhone() : in.phone().trim();
        if (!name.equals(a.getName())) changes.add(new FieldChange("Name", a.getName(), name));
        if (!phone.equals(a.getPhone())) changes.add(new FieldChange("Phone", a.getPhone(), phone));
        a.update(name, phone);
        if (in.roleId() != null && !in.roleId().equals(a.getRole().getId())) {
            if (a.getId().equals(currentUser.get().id())) throw new ConflictException("You can’t change your own role.");
            PlatformRole next = role(in.roleId());
            roles.withinMyAccess(next.getPerms());
            if (a.getRole().isLocked() && !next.isLocked()) keepOneFullAccess(a);
            changes.add(new FieldChange("Role", a.getRole().getName(), next.getName()));
            a.setRole(next);
        }
        if (!changes.isEmpty()) audit.record(null, "Platform user updated", ENTITY, a.getId(), changes);
        return PlatformUserResponse.of(a);
    }

    public PlatformUserResponse setStatus(String id, String status) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform users");
        boolean disable;
        if ("Disabled".equals(status)) disable = true;
        else if ("Active".equals(status)) disable = false;
        else throw FieldErrorsException.of("status", "Choose Active or Disabled.");
        SuperAdmin a = find(id);
        if (disable && a.getId().equals(currentUser.get().id())) {
            throw new ConflictException("You can’t disable your own account.");
        }
        mayChange(a);
        AccountStatus before = a.getStatus();
        if (disable == (before == AccountStatus.DISABLED)) return PlatformUserResponse.of(a);
        if (disable) {
            if (a.getRole().isLocked() && before == AccountStatus.ACTIVE) keepOneFullAccess(a);
            a.disable();
        } else {
            a.enable();
        }
        audit.record(null, disable ? "Platform user disabled" : "Platform user enabled", ENTITY, a.getId(),
                List.of(new FieldChange("Account", before.label(), a.getStatus().label())));
        if (disable) {
            // Flushes and clears the persistence context, so this goes last and the record is read again.
            sessions.endAll(UserKind.SUPER, a.getId());
            return PlatformUserResponse.of(find(id));
        }
        return PlatformUserResponse.of(a);
    }

    /** Returns the toast text. */
    public String resendInvite(String id) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform users");
        SuperAdmin a = find(id);
        usable(a);
        if (a.hasPassword())
            throw new ConflictException("This person has already accepted their invite. Send a password reset instead.");
        accountEmails.sendInvite(UserKind.SUPER, a.getId(), a.getName(), a.getEmail(),
                "You’ve been invited to T-Medical admin");
        audit.record(null, "Invite resent", ENTITY, a.getId(), List.of());
        return "Invite sent to %s.".formatted(a.getEmail());
    }

    /** Returns the toast text. */
    public String sendPasswordReset(String id) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform users");
        SuperAdmin a = find(id);
        usable(a);
        if (!a.hasPassword())
            throw new ConflictException("This person hasn’t accepted their invite yet. Resend the invite instead.");
        accountEmails.sendPasswordReset(UserKind.SUPER, a.getId(), a.getName(), a.getEmail());
        audit.record(null, "Password reset sent", ENTITY, a.getId(), List.of());
        return "Password reset link sent to %s.".formatted(a.getEmail());
    }

    /* ---------- Helpers ---------- */

    /** Nobody may change someone who has more access than they do. */
    private void mayChange(SuperAdmin a) {
        try {
            roles.withinMyAccess(a.getRole().getPerms());
        } catch (ForbiddenException e) {
            throw new ForbiddenException("You can’t change someone who has more access than you.");
        }
    }

    private void keepOneFullAccess(SuperAdmin leaving) {
        if (admins.countOtherActiveFullAccess(leaving.getId()) == 0) {
            throw new ConflictException("Keep at least one active Super Admin with full access.");
        }
    }

    private static void usable(SuperAdmin a) {
        if (a.getStatus() == AccountStatus.DISABLED)
            throw new ConflictException("This account is disabled. Enable it first.");
    }

    private PlatformRole role(String id) {
        try {
            return roles.find(id);
        } catch (ResourceNotFoundException e) {
            throw FieldErrorsException.of("roleId", "Choose a role.");
        }
    }

    private SuperAdmin find(String id) {
        return admins.findById(id).orElseThrow(() -> new ResourceNotFoundException("Platform user", id));
    }
}
