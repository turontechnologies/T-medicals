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
}
