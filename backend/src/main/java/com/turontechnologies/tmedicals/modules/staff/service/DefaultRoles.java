package com.turontechnologies.tmedicals.modules.staff.service;

import static com.turontechnologies.tmedicals.security.Module.CONSULTATION;
import static com.turontechnologies.tmedicals.security.Module.FINANCE;
import static com.turontechnologies.tmedicals.security.Module.LABORATORY;
import static com.turontechnologies.tmedicals.security.Module.PATIENTS;
import static com.turontechnologies.tmedicals.security.Module.PHARMACY;
import static com.turontechnologies.tmedicals.security.Module.ROSTER;
import static com.turontechnologies.tmedicals.security.Module.SETTINGS;
import static com.turontechnologies.tmedicals.security.Module.STAFF;

import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.security.Module;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The roles every hospital starts with ({@code defaultRoles} in the frontend's core.ts). */
final class DefaultRoles {

    private DefaultRoles() {}

    static String adminRoleId(String hospitalId) {
        return hospitalId + "-admin";
    }

    static List<Role> forHospital(String hospitalId) {
        Map<Module, Integer> everything = new EnumMap<>(Module.class);
        for (Module module : Module.values()) everything.put(module, 3);
        return List.of(
                new Role(adminRoleId(hospitalId), hospitalId, "Global Admin",
                        "Full access to everything in the hospital.", true, everything),
                role(hospitalId, "reception", "Receptionist",
                        "Registers patients, books consultations and takes payments.",
                        Map.of(PATIENTS, 2, CONSULTATION, 2, FINANCE, 2, ROSTER, 1)),
                role(hospitalId, "doctor", "Doctor",
                        "Conducts consultations, prescribes and requests investigations.",
                        Map.of(PATIENTS, 1, CONSULTATION, 3, PHARMACY, 1, LABORATORY, 1, ROSTER, 1)),
                role(hospitalId, "pharmacist", "Pharmacist",
                        "Reviews prescriptions, dispenses and manages drug stock.",
                        Map.of(PATIENTS, 1, PHARMACY, 3, FINANCE, 1, ROSTER, 1)),
                role(hospitalId, "lab", "Lab Scientist",
                        "Processes investigations and records results.",
                        Map.of(PATIENTS, 1, LABORATORY, 3, FINANCE, 1, ROSTER, 1)),
                role(hospitalId, "accounts", "Accountant",
                        "Takes payments, reviews bills and approves refunds.",
                        Map.of(PATIENTS, 1, FINANCE, 3, STAFF, 1, ROSTER, 1, SETTINGS, 1)));
    }

    /** Modules not listed get level 0. */
    private static Role role(String hospitalId, String key, String name, String description, Map<Module, Integer> some) {
        Map<Module, Integer> perms = new EnumMap<>(Module.class);
        for (Module module : Module.values()) perms.put(module, some.getOrDefault(module, 0));
        return new Role(hospitalId + "-" + key, hospitalId, name, description, false, perms);
    }
}
