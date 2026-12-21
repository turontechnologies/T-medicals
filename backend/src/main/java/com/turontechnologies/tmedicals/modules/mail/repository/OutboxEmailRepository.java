package com.turontechnologies.tmedicals.modules.mail.repository;

import com.turontechnologies.tmedicals.modules.mail.entity.OutboxEmail;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxEmailRepository extends JpaRepository<OutboxEmail, String> {

    @Transactional
    @Modifying
    @Query("update OutboxEmail e set e.sentAt = :at where e.id = :id")
    void markSent(String id, Instant at);

    @Transactional
    @Modifying
    @Query("update OutboxEmail e set e.failedAt = :at where e.id = :id")
    void markFailed(String id, Instant at);
}
