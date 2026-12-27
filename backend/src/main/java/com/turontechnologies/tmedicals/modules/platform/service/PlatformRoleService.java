package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformRoleInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformRoleView;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformRoleRepository;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The platform Roles tab (contract §16.8, story SA-08). Rules follow {@code savePlatformRole} in core.ts. */
@Service
@RequiredArgsConstructor
@Transactional
public class PlatformRoleService {

    static final String ENTITY = "Platform role";

    /** The highest level of each area, as {@code PLATFORM_AREAS} in core.ts lists them. */
    static final Map<PlatformArea, Integer> MAX = Map.of(PlatformArea.DASHBOARD, 1, PlatformArea.HOSPITALS, 3,
            PlatformArea.PATIENTS, 1, PlatformArea.FINANCE, 3, PlatformArea.SETTINGS, 3);

    private final PlatformRoleRepository roles;
    private final SuperAdminRepository admins;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<PlatformRoleView> list() {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 1, "view platform roles");
        Map<String, Long> counts = admins.countByRole().stream()
                .collect(Collectors.toMap(SuperAdminRepository.RoleCount::getRoleId, SuperAdminRepository.RoleCount::getTotal));
        return roles.findAll().stream()
                .sorted(Comparator.comparing((PlatformRole r) -> !r.isLocked())
                        .thenComparing(PlatformRole::getName, String.CASE_INSENSITIVE_ORDER))
                .map(r -> PlatformRoleView.of(r, counts.getOrDefault(r.getId(), 0L)))
                .toList();
    }

    public PlatformRoleView create(PlatformRoleInput in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform roles");
        String name = name(in);
        unique(name, null);
        Map<PlatformArea, Integer> perms = perms(in.perms());
        withinMyAccess(perms);
        PlatformRole r = roles.save(new PlatformRole(ids.next(IdSequence.PLATFORM_ROLE), name,
                description(in.description()), false, perms));
        audit.record(null, "Platform role created", ENTITY, r.getId(), Arrays.stream(PlatformArea.values())
                .filter(a -> perms.get(a) > 0)
                .map(a -> new FieldChange(a.label(), null, perms.get(a)))
                .toList());
        return PlatformRoleView.of(r, 0L);
    }

    public PlatformRoleView update(String id, PlatformRoleInput in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform roles");
        PlatformRole r = find(id);
        if (r.isLocked()) throw new ConflictException("This role can’t be changed.");
        String name = name(in);
        unique(name, r.getId());
        Map<PlatformArea, Integer> perms = perms(in.perms());
        // Neither the old access nor the new may be more than the editor's own.
        withinMyAccess(r.getPerms());
        withinMyAccess(perms);
        String description = description(in.description());
        List<FieldChange> changes = new ArrayList<>();
        if (!name.equals(r.getName())) changes.add(new FieldChange("Name", r.getName(), name));
        String before = r.getDescription() == null ? "" : r.getDescription();
        if (!description.equals(before)) changes.add(new FieldChange("Description", before, description));
        for (PlatformArea a : PlatformArea.values()) {
            if (r.level(a) != perms.get(a)) changes.add(new FieldChange(a.label(), r.level(a), perms.get(a)));
        }
        if (!changes.isEmpty()) {
            r.rename(name, description);
            r.setPerms(perms);
            audit.record(null, "Platform role changed", ENTITY, r.getId(), changes);
        }
        return PlatformRoleView.of(r, null);
    }

    public void delete(String id) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "manage platform roles");
        PlatformRole r = find(id);
        if (r.isLocked()) throw new ConflictException("This role can’t be deleted.");
        if (admins.existsByRoleId(r.getId()))
            throw new ConflictException("People still have this role. Move them to another role first.");
        roles.delete(r);
        audit.record(null, "Platform role deleted", ENTITY, r.getId(), List.of(new FieldChange("Name", r.getName(), null)));
    }

    PlatformRole find(String id) {
        return roles.findById(id).orElseThrow(() -> new ResourceNotFoundException("Role", id));
    }

    /** Nobody may hand out more access than they have themselves. */
    void withinMyAccess(Map<PlatformArea, Integer> perms) {
        var me = currentUser.get();
        for (var e : perms.entrySet()) {
            if (e.getValue() > me.level(e.getKey().label())) {
                throw new ForbiddenException("You can’t give more access than you have yourself.");
            }
        }
    }

    private static String name(PlatformRoleInput in) {
        if (in == null || in.name() == null || in.name().isBlank()) throw FieldErrorsException.of("name", "Enter a name.");
        String name = in.name().trim().replaceAll("\\s+", " ");
        if (name.length() > 60) throw FieldErrorsException.of("name", "Use a shorter name.");
        return name;
    }

    private static String description(String d) {
        String v = d == null ? "" : d.trim();
        if (v.length() > 300) throw FieldErrorsException.of("description", "Use a shorter description.");
        return v;
    }

    private void unique(String name, String self) {
        boolean taken = roles.findAll().stream()
                .anyMatch(r -> !r.getId().equals(self) && r.getName().equalsIgnoreCase(name));
        if (taken) throw new ConflictException("A role called %s already exists.".formatted(name));
    }

    /** Areas left out mean 0. */
    private static Map<PlatformArea, Integer> perms(Map<String, Integer> in) {
        Map<PlatformArea, Integer> out = new EnumMap<>(PlatformArea.class);
        for (PlatformArea a : PlatformArea.values()) out.put(a, 0);
        if (in == null) return out;
        for (var e : in.entrySet()) {
            PlatformArea a = Arrays.stream(PlatformArea.values()).filter(x -> x.label().equals(e.getKey())).findFirst()
                    .orElseThrow(() -> FieldErrorsException.of("perms", "Unknown area: " + e.getKey() + "."));
            Integer level = e.getValue();
            int max = MAX.get(a);
            if (level == null || level < 0 || level > max)
                throw FieldErrorsException.of("perms." + e.getKey(), "Choose a level from 0 to %d.".formatted(max));
            out.put(a, level);
        }
        return out;
    }
}
