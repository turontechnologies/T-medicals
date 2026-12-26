package com.turontechnologies.tmedicals.modules.staff.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Roles and Users tabs (contract §13.4–13.5). */
public final class RoleDtos {

    private RoleDtos() {}

    /** {@code perms} has every module, 0 for none. {@code staffCount} is only on the list. */
    public record RoleView(String id, String hospitalId, String name, String description, boolean locked, Map<String, Integer> perms,
            Integer staffCount) {
        public static RoleView of(Role r, Integer staffCount) {
            Map<String, Integer> perms = new LinkedHashMap<>();
            for (Module m : Module.values()) perms.put(m.label(), r.getPerms().getOrDefault(m, 0));
            return new RoleView(r.getId(), r.getHospitalId(), r.getName(), r.getDescription() == null ? "" : r.getDescription(),
                    r.isLocked(), perms, staffCount);
        }
    }

    public record RoleInput(String name, String description, Map<String, Integer> perms) {}

    /** {@code MODULES} in core.ts: the label of each level 0–3, and the checklist wording for 1–3. */
    public record ModuleDef(String key, String label, List<String> levels, List<String> checks) {}

    public static final List<ModuleDef> MODULES = List.of(
            new ModuleDef("patients", "Patients",
                    List.of("No access", "View patients", "Register & book", "Edit patient records"),
                    List.of("Can view patients", "Register patients and book visits", "Edit patient records")),
            new ModuleDef("consultation", "Consultation",
                    List.of("No access", "View queue", "Book & manage queue", "Conduct consultations"),
                    List.of("Can view the consultation queue", "Book and manage the queue", "Conduct consultations")),
            new ModuleDef("pharmacy", "Pharmacy",
                    List.of("No access", "View", "Process & dispense", "Manage stock & prices"),
                    List.of("Can view pharmacy", "Process and dispense prescriptions", "Manage stock and prices")),
            new ModuleDef("laboratory", "Laboratory",
                    List.of("No access", "View", "Process & enter results", "Manage tests"),
                    List.of("Can view laboratory", "Process tests and enter results", "Manage tests and prices")),
            new ModuleDef("finance", "Finance",
                    List.of("No access", "View", "Record payments", "Approve refunds & adjust bills"),
                    List.of("Can view finance", "Record payments", "Approve refunds and adjust bills")),
            new ModuleDef("staff", "Staff Records", List.of("No access", "View", "Add & edit staff", "Manage staff"),
                    List.of("Can view staff records", "Add and edit staff", "Manage staff")),
            new ModuleDef("roster", "Roster", List.of("No access", "View", "Edit shifts", "Manage roster"),
                    List.of("Can view the roster", "Edit shifts", "Manage the roster")),
            new ModuleDef("settings", "Settings",
                    List.of("No access", "View", "Edit details & fees", "Manage users & roles"),
                    List.of("Can view settings", "Edit hospital details and fees", "Manage users and roles")));

    public static String levelLabel(Module m, int level) {
        return MODULES.stream().filter(d -> d.key().equals(m.label())).findFirst().orElseThrow().levels().get(level);
    }

    public static String moduleLabel(Module m) {
        return MODULES.stream().filter(d -> d.key().equals(m.label())).findFirst().orElseThrow().label();
    }

    /** A row on the Users tab. */
    public record UserRow(String id, String name, String email, String photo, StaffResponse.RoleRef role,
            Account account) {}

    public record Account(AccountStatus status, @JsonInclude(JsonInclude.Include.ALWAYS) Instant lastSignIn) {}

    public record RoleIdInput(String roleId) {}

    public record AccountInput(String status) {}
}
