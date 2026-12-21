package com.turontechnologies.tmedicals.modules.patients.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.patients.entity.Hmo;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** One line of the patient list (contract §5.1). */
public record PatientRow(
        String id,
        String name,
        String sex,
        LocalDate dob,
        String phone,
        String photo,
        PatientStatus status,
        String registrationBillId,
        int age,
        @JsonInclude(JsonInclude.Include.ALWAYS) Hmo hmo,
        Instant lastVisitAt,
        List<String> allergies,
        long registrationBalance) {}
