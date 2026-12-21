package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.TransactionSpecs;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The hospital's transaction list and export (contract §9.8, §9.9). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TransactionService {

    private final PaymentTransactionRepository transactions;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final BillViews views;

    public record Filter(
            String q, String billId, PaymentMethod method, BillService service, TransactionType type, LocalDate from,
            LocalDate to) {}

    public PageResponse<TransactionResponse> list(Filter filter, Pageable pageable) {
        currentUser.require(Module.FINANCE, 1, "view transactions");
        Page<PaymentTransaction> page = transactions.findAll(spec(filter), pageable);
        return PageResponse.from(
                new PageImpl<>(views.transactions(page.getContent()), pageable, page.getTotalElements()));
    }

    public List<TransactionResponse> export(Filter filter, Pageable firstRows) {
        currentUser.require(Module.FINANCE, 1, "export transactions");
        return views.transactions(transactions.findAll(spec(filter), firstRows).getContent());
    }

    private Specification<PaymentTransaction> spec(Filter f) {
        var range = calendar.range(f.from(), f.to());
        return Specs.all(
                TransactionSpecs.inHospital(currentUser.hospitalId()), TransactionSpecs.matching(f.q()),
                TransactionSpecs.bill(f.billId()), TransactionSpecs.method(f.method()),
                TransactionSpecs.service(f.service()), TransactionSpecs.type(f.type()),
                TransactionSpecs.between(range.from(), range.to()));
    }
}
