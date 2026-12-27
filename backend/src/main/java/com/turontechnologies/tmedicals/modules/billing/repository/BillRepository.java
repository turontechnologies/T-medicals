package com.turontechnologies.tmedicals.modules.billing.repository;

import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BillRepository extends JpaRepository<Bill, String>, JpaSpecificationExecutor<Bill> {

    Optional<Bill> findByIdAndHospitalId(String id, String hospitalId);

    /**
     * Loads a bill and holds a row lock until the transaction ends. Every change to a bill's money
     * goes through here, so two cashiers can't both take the last ₦5,000.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.id = :id and b.hospitalId = :hospitalId")
    Optional<Bill> lockByIdAndHospitalId(String id, String hospitalId);

    /** For online payments settled by Paystack's webhook, where there is no signed-in hospital. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.id = :id")
    Optional<Bill> lockById(String id);

    /** What is still owed on open bills, as {@code BillTotals.balance} works it out (contract §10.1). */
    @Query("""
            select coalesce(sum(b.total - b.paid + b.refunded), 0) as amount, count(b) as bills from Bill b
            where b.hospitalId = :hospitalId and b.cancelledAt is null and b.total - b.paid + b.refunded > 0
            """)
    Outstanding outstanding(String hospitalId);

    interface Outstanding {
        long getAmount();

        long getBills();
    }
}
