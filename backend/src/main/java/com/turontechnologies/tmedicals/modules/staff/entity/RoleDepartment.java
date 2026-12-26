package com.turontechnologies.tmedicals.modules.staff.entity;

import com.turontechnologies.tmedicals.security.Module;
import java.util.List;
import java.util.Map;

/** {@code deptForRole} in core.ts: the department a staff member belongs to follows from their role. */
public final class RoleDepartment {

    private RoleDepartment() {}

    private static final Map<String, Department> FIXED = Map.of(
            "admin", Department.ADMINISTRATION,
            "reception", Department.RECEPTION,
            "doctor", Department.CONSULTATION,
            "pharmacist", Department.PHARMACY,
            "lab", Department.LABORATORY,
            "accounts", Department.FINANCE);

    private static final List<Map.Entry<Module, Department>> ORDER = List.of(
            Map.entry(Module.CONSULTATION, Department.CONSULTATION),
            Map.entry(Module.PHARMACY, Department.PHARMACY),
            Map.entry(Module.LABORATORY, Department.LABORATORY),
            Map.entry(Module.FINANCE, Department.FINANCE),
            Map.entry(Module.PATIENTS, Department.RECEPTION));

    public static Department of(Role role) {
        String id = role.getId();
        Department fixed = FIXED.get(id.substring(id.lastIndexOf('-') + 1));
        if (fixed != null) return fixed;
        Map<Module, Integer> perms = role.getPerms();
        if (perms.getOrDefault(Module.SETTINGS, 0) >= 3) return Department.ADMINISTRATION;
        int best = 0;
        Department dept = Department.ADMINISTRATION;
        for (var e : ORDER) {
            int level = perms.getOrDefault(e.getKey(), 0);
            if (level > best) {
                best = level;
                dept = e.getValue();
            }
        }
        return dept;
    }
}
