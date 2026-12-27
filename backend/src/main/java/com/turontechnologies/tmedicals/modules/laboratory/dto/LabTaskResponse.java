package com.turontechnologies.tmedicals.modules.laboratory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTestOrder;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import java.time.Instant;
import java.util.List;

/** {@code LabTask} with its refs expanded (contract §8). */
public record LabTaskResponse(
        String id,
        String hospitalId,
        PatientRef patient,
        String patientId,
        String consultationId,
        StaffRef doctor,
        String doctorId,
        LabTaskStatus status,
        boolean readyToStart,
        Instant createdAt,
        @JsonInclude(JsonInclude.Include.ALWAYS) Instant paidAt,
        Instant startedAt,
        ActorRef startedBy,
        Instant completedAt,
        ActorRef completedBy,
        Instant cancelledAt,
        String clinicalNote,
        List<Test> tests,
        String billId,
        BillTotals bill,
        Can can) {

    public record Test(
            String testId, String name, long price, String unit, String range, String status,
            @JsonInclude(JsonInclude.Include.ALWAYS) LabResultView result, List<LabResultView> previous,
            LabTestOrder.Cancellation cancelled) {}

    /** What the caller may do now. */
    public record Can(boolean start, boolean enterResults, boolean cancelTests, boolean complete) {}
}
