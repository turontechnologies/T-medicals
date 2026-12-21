package com.turontechnologies.tmedicals.modules.consultations.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.consultations.entity.Amendment;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.consultations.entity.Draft;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * {@code Consultation} in domain.ts with its refs expanded (contract §6). Clinical fields, from
 * {@code vitals} to {@code draft}, are left out for callers below consultation 3.
 */
public record ConsultationResponse(
        String id,
        String hospitalId,
        PatientRef patient,
        String patientId,
        Type type,
        String typeId,
        @JsonInclude(JsonInclude.Include.ALWAYS) StaffRef doctor,
        @JsonInclude(JsonInclude.Include.ALWAYS) String doctorId,
        ConsultationStatus status,
        Instant bookedAt,
        ActorRef bookedBy,
        Instant queuedAt,
        Instant startedAt,
        Instant completedAt,
        Instant cancelledAt,
        String billId,
        BillTotals bill,
        Map<String, Object> vitals,
        String complaint,
        String history,
        String exam,
        String diagnosis,
        String notes,
        String followUp,
        List<String> outcome,
        String pharmacyTaskId,
        String labTaskId,
        List<Amendment> amendments,
        Draft draft,
        Can can) {

    public record Type(String id, String name, long fee) {}

    public record Can(boolean start, @com.fasterxml.jackson.annotation.JsonProperty("continue") boolean cont,
            boolean amend, boolean pay) {}
}
