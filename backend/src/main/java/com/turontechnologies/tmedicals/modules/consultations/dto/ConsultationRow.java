package com.turontechnologies.tmedicals.modules.consultations.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import java.time.Instant;
import java.util.List;

/** One line of a consultation list (contract §6.1). {@code diagnosis} only for consultation 3. */
public record ConsultationRow(
        String id,
        ConsultationStatus status,
        Instant bookedAt,
        Instant queuedAt,
        Instant startedAt,
        Instant completedAt,
        List<String> outcome,
        String billId,
        String diagnosis,
        PatientRef patient,
        @JsonInclude(JsonInclude.Include.ALWAYS) StaffRef doctor,
        Type type,
        long balance,
        Can can) {

    public record Type(String id, String name) {}

    public record Can(boolean start, @JsonProperty("continue") boolean cont, boolean pay) {}
}
