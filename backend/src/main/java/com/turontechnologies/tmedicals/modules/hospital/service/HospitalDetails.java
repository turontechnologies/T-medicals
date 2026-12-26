package com.turontechnologies.tmedicals.modules.hospital.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalPatch;
import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/** Applies an edit to a hospital's details, for the platform (§16.2) and the hospital's own settings (§13.2). */
final class HospitalDetails {

    private HospitalDetails() {}

    /** The changes made, for the audit entry. {@code code} is checked by the caller. */
    static List<FieldChange> apply(Hospital h, HospitalPatch in) {
        List<FieldChange> changes = new ArrayList<>();
        text(changes, "name", h.getName(), in.name(), h::setName);
        text(changes, "type", h.getType(), in.type(), h::setType);
        text(changes, "reg", h.getReg(), in.reg(), h::setReg);
        text(changes, "email", h.getEmail(), in.email() == null ? null : in.email().trim().toLowerCase(Locale.ROOT), h::setEmail);
        text(changes, "phone", h.getPhone(), in.phone(), h::setPhone);
        text(changes, "website", h.getWebsite(), in.website(), h::setWebsite);
        text(changes, "address", h.getAddress(), in.address(), h::setAddress);
        text(changes, "city", h.getCity(), in.city(), h::setCity);
        text(changes, "state", h.getState(), in.state(), h::setState);
        text(changes, "currency", h.getCurrency(), in.currency(), h::setCurrency);
        if (in.beds() != null && in.beds() != h.getBeds()) {
            changes.add(new FieldChange("beds", h.getBeds(), in.beds()));
            h.setBeds(in.beds());
        }
        if (in.logo() != null) {
            String logo = in.logo().isEmpty() ? null : in.logo();
            if (!Objects.equals(logo, h.getLogo())) {
                // The image itself is too big for the audit trail
                changes.add(new FieldChange("logo", null, logo == null ? "removed" : "updated"));
                h.setLogo(logo);
            }
        }
        return changes;
    }

    private static void text(List<FieldChange> changes, String field, String from, String to, Consumer<String> set) {
        if (to == null || to.trim().equals(from)) return;
        changes.add(new FieldChange(field, from, to.trim()));
        set.accept(to.trim());
    }
}
