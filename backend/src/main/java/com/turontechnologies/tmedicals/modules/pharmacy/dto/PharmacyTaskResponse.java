package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Dispensing;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Substitution;
import java.time.Instant;
import java.util.List;

/** {@code PharmacyTask} with its refs expanded (contract §7). */
public record PharmacyTaskResponse(
        String id,
        String hospitalId,
        PatientRef patient,
        String patientId,
        String consultationId,
        StaffRef doctor,
        String doctorId,
        PharmacyTaskStatus status,
        Instant createdAt,
        Instant completedAt,
        List<Item> items,
        List<Dispensing> dispensings,
        String billId,
        BillTotals bill,
        @JsonInclude(JsonInclude.Include.ALWAYS) Cancellation cancelled,
        Can can) {

    /** {@code stock} and {@code unit} come from the drug now, for the dispense dialog. */
    public record Item(
            String drugId, String name, String dose, String freq, String duration, int qty, int billQty,
            int dispensed, int stock, String unit, @JsonInclude(JsonInclude.Include.ALWAYS) Substitution sub) {}

    public record Cancellation(ActorRef by, Instant at, String reason) {}

    /** What the caller may do now. {@code decide} is the prescribing doctor answering a substitution. */
    public record Can(boolean adjust, boolean substitute, boolean decide, boolean dispense, boolean cancel) {}
}
