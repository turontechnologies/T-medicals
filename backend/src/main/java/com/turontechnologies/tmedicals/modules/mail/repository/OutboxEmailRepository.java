package com.turontechnologies.tmedicals.modules.mail.repository;

import com.turontechnologies.tmedicals.modules.mail.entity.OutboxEmail;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxEmailRepository extends JpaRepository<OutboxEmail, String> {

    /**
     * Takes the next attempt. Returns 0 if someone else already took it (the dispatcher and the retry job, or two
     * instances), so each attempt is made once. {@code leaseUntil} is when an attempt that never finishes is retried.
     */
    @Transactional
    @Modifying
    @Query("""
            update OutboxEmail e set e.attempts = e.attempts + 1, e.nextAttemptAt = :leaseUntil
            where e.id = :id and e.attempts = :seen and e.sentAt is null and e.gaveUpAt is null
            """)
    int claim(String id, int seen, Instant leaseUntil);

    @Transactional
    @Modifying
    @Query("update OutboxEmail e set e.sentAt = :at, e.body = null, e.nextAttemptAt = null where e.id = :id")
    void markSent(String id, Instant at);

    @Transactional
    @Modifying
    @Query("update OutboxEmail e set e.failedAt = :at where e.id = :id")
    void markFailed(String id, Instant at);

    @Transactional
    @Modifying
    @Query("""
            update OutboxEmail e set e.failedAt = :at, e.gaveUpAt = :at, e.body = null, e.nextAttemptAt = null
            where e.id = :id
            """)
    void giveUp(String id, Instant at);

    /** Unsent emails whose next try is due. Rows from before retries existed have no body and are left alone. */
    @Query("""
            select e from OutboxEmail e
            where e.sentAt is null and e.gaveUpAt is null and e.body is not null and e.nextAttemptAt <= :now
            order by e.nextAttemptAt
            """)
    List<OutboxEmail> findDue(Instant now, Pageable page);
}
