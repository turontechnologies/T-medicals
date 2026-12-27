package com.turontechnologies.tmedicals.modules.laboratory.dto;

import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import java.time.Instant;
import java.util.List;

/**
 * One line of a lab request list (contract §8.1). {@code results} is filled only for the
 * patient profile (§5.9): each test's current result.
 */
public record LabTaskRow(
        String id,
        LabTaskStatus status,
        Instant createdAt,
        Instant paidAt,
        Instant completedAt,
        String consultationId,
        String billId,
        PatientRef patient,
        StaffRef doctor,
        List<String> tests,
        long billTotal,
        BillStatus billStatus,
        boolean readyToStart,
        List<Result> results) {

    public record Result(
            String testId, String name, String status, String value, String flag, String unit, String range,
            Instant at) {}
}
