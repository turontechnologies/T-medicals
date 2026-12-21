package com.turontechnologies.tmedicals.modules.billing.repository;

import com.turontechnologies.tmedicals.modules.billing.entity.OnlinePayment;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OnlinePaymentRepository extends JpaRepository<OnlinePayment, String> {

    /** Verify and the webhook may arrive together: the lock lets only one of them settle it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OnlinePayment o where o.reference = :reference")
    Optional<OnlinePayment> lock(String reference);
}
