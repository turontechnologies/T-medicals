package com.turontechnologies.tmedicals.modules.pharmacy.listener;

import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.event.BillCancelled;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A paid Pharmacy bill readies the prescription; a cancelled one cancels it. Same transaction as billing. */
@Component
@RequiredArgsConstructor
public class PharmacyBillListener {

    private final PharmacyTaskService tasks;

    @EventListener
    public void on(BillFullyPaid paid) {
        if (paid.refType() == RefType.PHARMACY) tasks.billPaid(paid.refId());
    }

    @EventListener
    public void on(BillCancelled cancelled) {
        if (cancelled.refType() == RefType.PHARMACY) {
            tasks.billCancelled(cancelled.refId(), cancelled.reason(), cancelled.at());
        }
    }
}
