package com.turontechnologies.tmedicals.modules.consultations.listener;

import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.event.BillCancelled;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * A paid consultation bill queues the patient; a cancelled one cancels a visit not yet started.
 * Both run inside the billing transaction, so the bill and the consultation never disagree.
 */
@Component
@RequiredArgsConstructor
public class ConsultationBillListener {

    private final ConsultationService consultations;

    @EventListener
    public void on(BillFullyPaid paid) {
        if (paid.refType() == RefType.CONSULTATION) consultations.paid(paid.refId(), paid.at());
    }

    @EventListener
    public void on(BillCancelled cancelled) {
        if (cancelled.refType() == RefType.CONSULTATION) {
            consultations.billCancelled(cancelled.refId(), cancelled.reason(), cancelled.at());
        }
    }
}
