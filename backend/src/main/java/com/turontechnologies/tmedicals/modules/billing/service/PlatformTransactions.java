package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.TransactionSpecs;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A hospital's money as Super Admins see it, with T-Medical's commission (contract §16.3). The caller checks access. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformTransactions {

    /** Later than any transaction, and still a date every database can store. */
    private static final Instant END = Instant.parse("9999-01-01T00:00:00Z");

    private final PaymentTransactionRepository transactions;
    private final BillViews views;

    public record Summary(long collectedThisMonth, long collectedAllTime, long commissionThisMonth, long refundsThisMonth) {}

    /** Successful transactions only, as the tab shows. Newest first comes from {@code pageable}. */
    public Page<TransactionResponse> list(String hospitalId, String q, String billId, PaymentMethod method,
            Pageable pageable) {
        Specification<PaymentTransaction> successful =
                (root, query, cb) -> cb.equal(root.get("status"), TransactionStatus.SUCCESSFUL);
        Page<PaymentTransaction> page = transactions.findAll(Specs.all(TransactionSpecs.inHospital(hospitalId),
                successful, TransactionSpecs.matching(q), TransactionSpecs.bill(billId),
                TransactionSpecs.method(method)), pageable);
        List<TransactionResponse> rows = views.transactions(page.getContent());
        List<TransactionResponse> withFees = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            withFees.add(rows.get(i).withPlatformFee(page.getContent().get(i).getPlatformFee()));
        }
        return new PageImpl<>(withFees, pageable, page.getTotalElements());
    }

    public Summary summary(String hospitalId, Instant monthStart) {
        long[] month = net(hospitalId, monthStart);
        long[] ever = net(hospitalId, Instant.EPOCH);
        return new Summary(month[0], ever[0], transactions.feeSince(hospitalId, TransactionStatus.SUCCESSFUL, monthStart),
                month[1]);
    }

    /** Payments minus refunds, and the refunds alone. */
    private long[] net(String hospitalId, Instant from) {
        long net = 0, refunds = 0;
        for (var t : transactions.byType(hospitalId, TransactionStatus.SUCCESSFUL, from, END)) {
            if (t.getType() == TransactionType.PAYMENT) net += t.getAmount();
            else {
                net -= t.getAmount();
                refunds += t.getAmount();
            }
        }
        return new long[] {net, refunds};
    }
}
