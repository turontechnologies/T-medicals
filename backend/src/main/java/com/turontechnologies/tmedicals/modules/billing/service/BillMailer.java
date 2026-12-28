package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.mail.service.MailService;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Emails the patient a new bill (contract §6.7 step 4), so they know what to pay before reaching the counter.
 * Patients without an email address get nothing. The mail leaves after the transaction commits (outbox).
 */
@Component
@RequiredArgsConstructor
class BillMailer {

    private final PatientLookup patients;
    private final HospitalLookup hospitals;
    private final MailService mail;

    void newBill(Bill bill) {
        var p = patients.card(bill.getPatientId());
        if (p.email() == null || p.email().isBlank()) return;
        var h = hospitals.contact(bill.getHospitalId());
        String service = bill.getService().label();
        String lines = bill.getLines().stream()
                .filter(l -> l.amount() > 0)
                .map(l -> "  %s × %d  %s".formatted(l.description(), l.qty(), Money.naira(l.amount())))
                .collect(Collectors.joining("\n"));
        mail.send(p.email(), "Your %s bill at %s".formatted(service.toLowerCase(Locale.ROOT), h.name()),
                """
                Hello %s,

                Here is your %s bill from %s.

                Bill %s
                %s
                Total: %s

                You can pay at the cashier's desk, or ask for a payment link.

                %s
                %s
                """.formatted(p.name(), service.toLowerCase(Locale.ROOT), h.name(), bill.getId(), lines,
                        Money.naira(bill.totals().balance()), h.name(), h.phone()));
    }
}
