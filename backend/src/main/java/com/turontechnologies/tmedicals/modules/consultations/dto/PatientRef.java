package com.turontechnologies.tmedicals.modules.consultations.dto;

import java.time.LocalDate;
import java.util.List;

/** The patient as a consultation shows them. */
public record PatientRef(
        String id, String name, String sex, LocalDate dob, int age, String phone, List<String> allergies, String photo) {}
