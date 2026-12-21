package com.turontechnologies.tmedicals.modules.patients.listener;

import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.patients.service.PatientService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A fully paid registration bill makes the patient Active, in the same transaction as the payment. */
@Component
@RequiredArgsConstructor
public class RegistrationPaidListener {

    private final PatientService patients;

    @EventListener
    public void on(BillFullyPaid paid) {
        if (paid.service() == BillService.REGISTRATION) patients.completeRegistration(paid.patientId(), paid.at());
    }
}
