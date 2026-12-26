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

    /* ---------- A staff member's Work tab (contract §11.6) ---------- */

    @org.springframework.data.jpa.repository.Query("""
            select count(t) from PaymentTransaction t where t.hospitalId = :hospitalId
            and t.recordedBy.id = :staffId and t.status = :status and t.at >= :from and t.at < :to
            """)
    long countRecordedBy(String hospitalId, String staffId,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status, java.time.Instant from,
            java.time.Instant to);

    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.hospitalId = :hospitalId
            and t.recordedBy.id = :staffId and t.status = :status and t.type = :type and t.at >= :from and t.at < :to
            """)
    long sumRecordedBy(String hospitalId, String staffId,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionType type, java.time.Instant from,
            java.time.Instant to);

    /* ---------- Dashboard "Collected today" (contract §4.1) ---------- */

    @org.springframework.data.jpa.repository.Query("""
            select count(t) from PaymentTransaction t where t.hospitalId = :hospitalId and t.status = :status
            and t.type = :type and t.at >= :from and t.at < :to
            """)
    long countBetween(String hospitalId, com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionType type, java.time.Instant from,
            java.time.Instant to);

    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.hospitalId = :hospitalId
            and t.status = :status and t.type = :type and t.at >= :from and t.at < :to
            """)
    long sumBetween(String hospitalId, com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionType type, java.time.Instant from,
            java.time.Instant to);
}
