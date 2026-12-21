package com.turontechnologies.tmedicals.modules.patients.dto;

/** A patient's profile, with which sections the caller may open. */
public record PatientView(PatientResponse patient, Can can) {

    public record Can(
            boolean edit, boolean suspend, boolean notes, boolean prescriptions, boolean lab, boolean bills,
            boolean activity, boolean book) {}
}
