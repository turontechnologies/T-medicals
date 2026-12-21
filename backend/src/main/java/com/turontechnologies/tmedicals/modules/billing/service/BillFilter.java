package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.repository.BillSpecs;
import java.time.LocalDate;
import java.util.Arrays;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import org.springframework.data.jpa.domain.Specification;

/**
 * Bill list filters (contract §9.1). {@code status} is a bill status label, or "Refund requested".
 * {@code from} and {@code to} are calendar days, both included.
 */
public record BillFilter(String q, BillService service, String status, LocalDate from, LocalDate to) {

    public static final String REFUND_REQUESTED = "Refund requested";

    Specification<Bill> spec(String hospitalId, HospitalCalendar calendar) {
        var range = calendar.range(from, to);
        return Specs.all(
                BillSpecs.inHospital(hospitalId), BillSpecs.matching(q), BillSpecs.service(service),
                BillSpecs.createdBetween(range.from(), range.to()), statusSpec());
    }

    private Specification<Bill> statusSpec() {
        if (status == null || status.isBlank()) return null;
        if (status.equals(REFUND_REQUESTED)) return BillSpecs.refundRequested();
        return BillSpecs.status(Arrays.stream(BillStatus.values())
                .filter(s -> s.label().equals(status))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("Choose a bill status from the list.")));
    }
}
