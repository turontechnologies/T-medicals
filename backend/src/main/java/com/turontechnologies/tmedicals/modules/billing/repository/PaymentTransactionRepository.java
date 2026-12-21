package com.turontechnologies.tmedicals.modules.billing.repository;

import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

/** Transactions are added and read, never changed or deleted. */
public interface PaymentTransactionRepository
        extends Repository<PaymentTransaction, String>, JpaSpecificationExecutor<PaymentTransaction> {

    PaymentTransaction save(PaymentTransaction tx);

    Optional<PaymentTransaction> findByIdAndHospitalId(String id, String hospitalId);

    Optional<PaymentTransaction> findById(String id);

    List<PaymentTransaction> findByBillIdOrderByAtDescIdDesc(String billId);
}
