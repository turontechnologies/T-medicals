package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** T-Medical's commission ({@code platformFee}) on successful transactions, for the platform screens. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformRevenue {

    private final PaymentTransactionRepository transactions;

    /** Commission per hospital id since {@code from}. Refunds carry a negative fee, so this is net. */
    public Map<String, Long> byHospital(Instant from) {
        Map<String, Long> fees = new HashMap<>();
        transactions.feesSince(TransactionStatus.SUCCESSFUL, from).forEach(f -> fees.put(f.getHospitalId(), f.getAmount()));
        return fees;
    }

    /** Commission on successful transactions in {@code [from, to)}, all hospitals. */
    public long between(Instant from, Instant to) {
        return transactions.feesBetween(TransactionStatus.SUCCESSFUL, from, to);
    }

    /** Payments minus refunds since {@code from}, per hospital id: what patients paid hospitals. */
    public Map<String, Long> collectedByHospital(Instant from) {
        Map<String, Long> net = new HashMap<>();
        transactions.totalsByHospital(TransactionStatus.SUCCESSFUL, from).forEach(t -> net.merge(t.getHospitalId(),
                t.getType() == com.turontechnologies.tmedicals.modules.billing.entity.TransactionType.PAYMENT
                        ? t.getAmount() : -t.getAmount(), Long::sum));
        return net;
    }

    /** One line of the commission export. {@code amount} is negative on refunds. */
    public record ExportRow(String id, Instant at, String hospitalId,
            com.turontechnologies.tmedicals.modules.billing.entity.BillService service,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionType type,
            com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod method, long amount, long platformFee) {}

    /** Successful transactions in {@code [from, to)}, newest first, at most {@code firstRows}. */
    public java.util.List<ExportRow> export(Instant from, Instant to, org.springframework.data.domain.Pageable firstRows) {
        org.springframework.data.jpa.domain.Specification<com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction>
                successful = (root, query, cb) -> cb.equal(root.get("status"), TransactionStatus.SUCCESSFUL);
        return transactions.findAll(com.turontechnologies.tmedicals.common.persistence.Specs.all(successful,
                        com.turontechnologies.tmedicals.modules.billing.repository.TransactionSpecs.between(from, to)),
                firstRows).stream()
                .map(t -> new ExportRow(t.getId(), t.getAt(), t.getHospitalId(), t.getService(), t.getType(),
                        t.getMethod(),
                        t.getType() == com.turontechnologies.tmedicals.modules.billing.entity.TransactionType.REFUND
                                ? -t.getAmount() : t.getAmount(),
                        t.getPlatformFee()))
                .toList();
    }

    /** Money collected (payments minus refunds) and commission kept (net of refunds) since {@code from}. */
    public record Month(long collected, long commission) {}

    /** {@link Month} per hospital, for the platform hospitals list (contract §16.2). Missing hospitals had none. */
    public Map<String, Month> monthByHospital(java.util.Collection<String> hospitalIds, Instant from) {
        if (hospitalIds.isEmpty()) return Map.of();
        Map<String, Month> out = new HashMap<>();
        transactions.moneyByHospital(hospitalIds, from).forEach(t -> {
            long collected = t.getType() == com.turontechnologies.tmedicals.modules.billing.entity.TransactionType.PAYMENT
                    ? t.getAmount() : -t.getAmount();
            out.merge(t.getHospitalId(), new Month(collected, t.getFee()),
                    (a, b) -> new Month(a.collected() + b.collected(), a.commission() + b.commission()));
        });
        return out;
    }
}
