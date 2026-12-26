package com.turontechnologies.tmedicals.modules.billing.service;

import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;
import static com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.plural;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.repository.BillRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.BillSpecs;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Link;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.AttentionSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.TileSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/**
 * "Collected today" (finance ≥ 1), today's unpaid bills (finance ≥ 2) and refunds to approve (finance ≥ 3).
 */
@Component
@RequiredArgsConstructor
class BillingDashboard implements DashboardSource {

    private final BillRepository bills;
    private final PaymentTransactionRepository transactions;
    private final HospitalCalendar calendar;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        int level = me.level(Module.FINANCE.label());
        if (level < 1) return;
        String hospitalId = me.hospitalId();
        var from = calendar.startOf(calendar.today());
        var to = calendar.startOf(calendar.today().plusDays(1));
        long count = transactions.countBetween(hospitalId, TransactionStatus.SUCCESSFUL, TransactionType.PAYMENT, from, to);
        long sum = transactions.sumBetween(hospitalId, TransactionStatus.SUCCESSFUL, TransactionType.PAYMENT, from, to);
        parts.tile(TileSlot.COLLECTED, new Tile("collected", "Collected today", sum, true, plural(count, "payment"),
                "/finance"));

        var mine = BillSpecs.inHospital(hospitalId);
        if (level >= 3) {
            for (Bill b : bills.findAll(Specs.all(mine, BillSpecs.refundRequested()),
                    PageRequest.of(0, 8, Sort.by("refundAt", "id"))).getContent()) {
                parts.attention(AttentionSlot.REFUND, "danger",
                        "Refund of %s on %s needs approval".formatted(naira(b.getRefundAmount()), b.getId()),
                        new Link("bill", b.getId()));
            }
        }
        if (level >= 2) {
            Specification<Bill> unpaid = Specification.anyOf(BillSpecs.status(BillStatus.UNPAID),
                    BillSpecs.status(BillStatus.PARTIALLY_PAID));
            long n = bills.count(Specs.all(mine, BillSpecs.createdBetween(from, to), unpaid));
            if (n > 0) parts.attention(AttentionSlot.UNPAID, "warning",
                    plural(n, "bill") + " from today still to be paid", Link.to("transactions"));
        }
    }
}
