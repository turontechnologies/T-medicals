package com.turontechnologies.tmedicals.modules.billing.dto;

import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import java.time.Instant;
import java.util.List;

/** What a printed or emailed receipt shows. */
public record Receipt(
        Hospital hospital,
        String transactionId,
        String billId,
        Instant at,
        Person patient,
        BillService service,
        List<BillLine> lines,
        long amount,
        PaymentMethod method,
        String reference,
        long balanceAfter,
        Person recordedBy) {

    public record Hospital(String name, String address, String phone, String logo) {}

    public record Person(String id, String name) {}
}
