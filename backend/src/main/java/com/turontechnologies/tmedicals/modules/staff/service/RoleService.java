package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.ModuleDef;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.RoleInput;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.RoleView;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.modules.staff.entity.RoleDepartment;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.repository.RoleRepository;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The Roles tab (contract §13.4, story HA-06). Rules follow {@code saveRole} and {@code deleteRole} in core.ts. */
@Service
@RequiredArgsConstructor
@Transactional
public class RoleService {

    static final String ENTITY = "Role";

    private final RoleRepository roles;
    private final StaffRepository staff;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<RoleView> list() {
        currentUser.require(Module.SETTINGS, 1, "view settings");
        String hospitalId = currentUser.hospitalId();
        Map<String, Long> counts = staff.countByRole(hospitalId).stream()
                .collect(Collectors.toMap(StaffRepository.RoleCount::getRoleId, StaffRepository.RoleCount::getTotal));
        return roles.findByHospitalId(hospitalId).stream()
                .sorted(Comparator.comparing((Role r) -> !r.isLocked())
                        .thenComparing(Role::getName, String.CASE_INSENSITIVE_ORDER))
                .map(r -> RoleView.of(r, counts.getOrDefault(r.getId(), 0L).intValue()))
                .toList();
    }

    public List<ModuleDef> modules() {
        currentUser.require(Module.SETTINGS, 1, "view settings");
        return RoleDtos.MODULES;
    }

    public RoleView create(RoleInput in) {
        currentUser.require(Module.SETTINGS, 3, "manage roles");
        String hospitalId = currentUser.hospitalId();
        String name = name(in);
        unique(hospitalId, name, null);
        Map<Module, Integer> perms = perms(in.perms());
        Role r = roles.save(new Role(hospitalId + "-" + ids.next(IdSequence.ROLE), hospitalId, name,
                description(in.description()), false, perms));
        audit.record(hospitalId, "Role created", ENTITY, r.getId(), Arrays.stream(Module.values())
                .filter(m -> perms.get(m) > 0)
                .map(m -> new FieldChange(RoleDtos.moduleLabel(m), null, RoleDtos.levelLabel(m, perms.get(m))))
                .toList());
        return RoleView.of(r, 0);
    }

    public RoleView update(String id, RoleInput in) {
        currentUser.require(Module.SETTINGS, 3, "manage roles");
        Role r = find(id);
        if (r.isLocked()) throw new ConflictException("The Global Admin role always has full access.");
        String name = name(in);
        unique(r.getHospitalId(), name, r.getId());
        Map<Module, Integer> perms = perms(in.perms());
        String description = description(in.description());
        List<FieldChange> changes = new ArrayList<>();
        if (!name.equals(r.getName())) changes.add(new FieldChange("Name", r.getName(), name));
        if (!description.equals(r.getDescription() == null ? "" : r.getDescription()))
            changes.add(new FieldChange("Description", r.getDescription(), description));
        for (Module m : Module.values()) {
            int before = r.getPerms().getOrDefault(m, 0);
            if (before != perms.get(m)) changes.add(new FieldChange(RoleDtos.moduleLabel(m),
                    RoleDtos.levelLabel(m, before), RoleDtos.levelLabel(m, perms.get(m))));
        }
        if (!changes.isEmpty()) {
            r.rename(name, description);
            r.setPerms(perms);
            // A custom role's department follows its highest level, so people with it may move.
            for (Staff s : staff.findByRoleId(r.getId())) s.assignRole(r, Set.of(RoleDepartment.of(r)));
            audit.record(r.getHospitalId(), "Role permissions changed", ENTITY, r.getId(), changes);
        }
        return RoleView.of(r, null);
    }

    public void delete(String id) {
        currentUser.require(Module.SETTINGS, 3, "manage roles");
        Role r = find(id);
        if (r.isLocked()) throw new ConflictException("The Global Admin role can’t be deleted.");
        if (staff.existsByRoleId(r.getId()))
            throw new ConflictException("Staff still have this role. Move them to another role first.");
        roles.delete(r);
        audit.record(r.getHospitalId(), "Role deleted", ENTITY, r.getId(),
                List.of(new FieldChange("Name", r.getName(), null)));
    }

    /* ---------- Helpers ---------- */

    private Role find(String id) {
        return roles.findByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private static String name(RoleInput in) {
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

    private void unique(String hospitalId, String name, String self) {
        boolean taken = roles.findByHospitalId(hospitalId).stream()
                .anyMatch(r -> !r.getId().equals(self) && r.getName().equalsIgnoreCase(name));
        if (taken) throw new ConflictException("A role called %s already exists.".formatted(name));
    }

    /** Missing modules mean 0. */
    private static Map<Module, Integer> perms(Map<String, Integer> in) {
        Map<Module, Integer> out = new EnumMap<>(Module.class);
        for (Module m : Module.values()) out.put(m, 0);
        if (in == null) return out;
        for (var e : in.entrySet()) {
            Module m = Arrays.stream(Module.values()).filter(x -> x.label().equals(e.getKey())).findFirst()
                    .orElseThrow(() -> FieldErrorsException.of("perms", "Unknown module: " + e.getKey() + "."));
            Integer level = e.getValue();
            if (level == null || level < 0 || level > 3)
                throw FieldErrorsException.of("perms." + e.getKey(), "Choose a level from 0 to 3.");
            out.put(m, level);
        }
        return out;
    }
}
