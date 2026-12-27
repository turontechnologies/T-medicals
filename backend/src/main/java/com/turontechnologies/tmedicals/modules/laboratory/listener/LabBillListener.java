package com.turontechnologies.tmedicals.modules.laboratory.listener;

import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.event.BillCancelled;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A paid Laboratory bill makes the request ready to start; a cancelled one cancels it. Same transaction as billing. */
@Component
@RequiredArgsConstructor
public class LabBillListener {

    private final LabTaskService tasks;

    @EventListener
    public void on(BillFullyPaid paid) {
        if (paid.refType() == RefType.LAB) tasks.billPaid(paid.refId(), paid.at());
    }

    @EventListener
    public void on(BillCancelled cancelled) {
        if (cancelled.refType() == RefType.LAB) tasks.billCancelled(cancelled.refId(), cancelled.reason(), cancelled.at());
    }
}
