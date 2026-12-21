package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import java.time.Instant;
import java.util.List;

/** One line of a prescription list (contract §7.1). */
public record PharmacyTaskRow(
        String id,
        PharmacyTaskStatus status,
        Instant createdAt,
        Instant completedAt,
        String consultationId,
        String billId,
        PatientRef patient,
        StaffRef doctor,
        List<String> drugs,
        long billTotal,
        BillStatus billStatus) {}
