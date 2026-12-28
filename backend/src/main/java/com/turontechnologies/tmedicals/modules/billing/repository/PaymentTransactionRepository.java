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

    /* ---------- Finance reports (contract §10) ---------- */

    /** Successful transactions in a period, totalled by type, method and service. */
    @org.springframework.data.jpa.repository.Query("""
            select t.type as type, t.method as method, t.service as service, coalesce(sum(t.amount), 0) as amount,
            count(t) as total from PaymentTransaction t where t.hospitalId = :hospitalId and t.status = :status
            and t.at >= :from and t.at < :to group by t.type, t.method, t.service
            """)
    List<Totals> totals(String hospitalId, com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            java.time.Instant from, java.time.Instant to);

    /** Successful transactions in a period, totalled by type: one chart point. */
    @org.springframework.data.jpa.repository.Query("""
            select t.type as type, coalesce(sum(t.amount), 0) as amount from PaymentTransaction t
            where t.hospitalId = :hospitalId and t.status = :status and t.at >= :from and t.at < :to group by t.type
            """)
    List<TypeTotal> byType(String hospitalId, com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            java.time.Instant from, java.time.Instant to);

    interface Totals {
        com.turontechnologies.tmedicals.modules.billing.entity.TransactionType getType();

        com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod getMethod();

        com.turontechnologies.tmedicals.modules.billing.entity.BillService getService();

        long getAmount();

        long getTotal();
    }

    interface TypeTotal {
        com.turontechnologies.tmedicals.modules.billing.entity.TransactionType getType();

        long getAmount();
    }

    /** T-Medical's commission on successful transactions since {@code from}, per hospital (contract §16.1). */
    @org.springframework.data.jpa.repository.Query("""
            select t.hospitalId as hospitalId, coalesce(sum(t.platformFee), 0) as amount from PaymentTransaction t
            where t.status = :status and t.at >= :from group by t.hospitalId
            """)
    List<HospitalFee> feesSince(com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            java.time.Instant from);

    interface HospitalFee {
        String getHospitalId();

        long getAmount();
    }

    /** One hospital's commission on successful transactions since {@code from} (contract §16.3). */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(t.platformFee), 0) from PaymentTransaction t
            where t.hospitalId = :hospitalId and t.status = :status and t.at >= :from
            """)
    long feeSince(String hospitalId, com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            java.time.Instant from);

    /** T-Medical's commission on successful transactions in a period, all hospitals (contract §16.5). */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(t.platformFee), 0) from PaymentTransaction t
            where t.status = :status and t.at >= :from and t.at < :to
            """)
    long feesBetween(com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status,
            java.time.Instant from, java.time.Instant to);

    /** Successful transactions since {@code from}, totalled per hospital and type (contract §16.5). */
    @org.springframework.data.jpa.repository.Query("""
            select t.hospitalId as hospitalId, t.type as type, coalesce(sum(t.amount), 0) as amount
            from PaymentTransaction t where t.status = :status and t.at >= :from group by t.hospitalId, t.type
            """)
    List<HospitalTypeTotal> totalsByHospital(
            com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus status, java.time.Instant from);

    interface HospitalTypeTotal {
        String getHospitalId();

        com.turontechnologies.tmedicals.modules.billing.entity.TransactionType getType();

        long getAmount();
    }

    /**
     * The commission a refund can still hand back on one bill: the fees on its percentage-charged payments, minus
     * what earlier refunds handed back (contract §9.6).
     */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(t.platformFee), 0) from PaymentTransaction t
            where t.billId = :billId and t.status = com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus.SUCCESSFUL
              and (t.type = com.turontechnologies.tmedicals.modules.billing.entity.TransactionType.REFUND
                   or t.commissionType = com.turontechnologies.tmedicals.modules.platform.entity.CommissionType.PERCENT)
            """)
    long refundableFeeOnBill(String billId);

    interface HospitalMoney {
        String getHospitalId();

        com.turontechnologies.tmedicals.modules.billing.entity.TransactionType getType();

        long getAmount();

        long getFee();
    }

    /** Successful transactions since {@code from} for some hospitals, with their fees, per hospital and type. */
    @org.springframework.data.jpa.repository.Query("""
            select t.hospitalId as hospitalId, t.type as type, coalesce(sum(t.amount), 0) as amount,
                   coalesce(sum(t.platformFee), 0) as fee
            from PaymentTransaction t
            where t.hospitalId in :ids and t.status = com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus.SUCCESSFUL
              and t.at >= :from
            group by t.hospitalId, t.type
            """)
    List<HospitalMoney> moneyByHospital(java.util.Collection<String> ids, java.time.Instant from);
}
