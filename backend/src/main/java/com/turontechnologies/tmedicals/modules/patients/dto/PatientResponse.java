package com.turontechnologies.tmedicals.modules.patients.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.modules.patients.entity.Hmo;
import com.turontechnologies.tmedicals.modules.patients.entity.NextOfKin;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** {@code Patient} in domain.ts, plus {@code age}. */
public record PatientResponse(
        String id,
        String hospitalId,
        PatientStatus status,
        String name,
        String sex,
        LocalDate dob,
        int age,
        String phone,
        String email,
        String address,
        @JsonInclude(JsonInclude.Include.ALWAYS) NextOfKin nok,
        String blood,
        String genotype,
        List<String> allergies,
        List<String> conditions,
        List<String> medications,
        @JsonInclude(JsonInclude.Include.ALWAYS) Hmo hmo,
        String photo,
        long credit,
        Instant createdAt,
        ActorRef createdBy,
        Instant registeredAt,
        String registrationBillId,
        String suspendedReason,
        Instant lastVisitAt) {

    public static PatientResponse from(Patient p, int age) {
        return new PatientResponse(
                p.getId(), p.getHospitalId(), p.getStatus(), p.getName(), p.getSex(), p.getDob(), age, p.getPhone(),
                p.getEmail(), p.getAddress(), p.getNok(), p.getBlood(), p.getGenotype(), p.getAllergies(),
                p.getConditions(), p.getMedications(), p.getHmo(), p.getPhoto(), p.getCredit(), p.getCreatedAt(),
                p.getCreatedBy().ref(), p.getRegisteredAt(), p.getRegistrationBillId(), p.getSuspendedReason(),
                p.getLastVisitAt());
    }
}
