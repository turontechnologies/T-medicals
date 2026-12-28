package com.turontechnologies.tmedicals.modules.auth.repository;

import com.turontechnologies.tmedicals.modules.auth.entity.AuthAttempt;
import com.turontechnologies.tmedicals.modules.auth.entity.AuthAttempt.Kind;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AuthAttemptRepository extends JpaRepository<AuthAttempt, Long> {

    long countByKindAndSubjectAndAtAfter(Kind kind, String subject, Instant after);

    Optional<AuthAttempt> findFirstByKindAndSubjectAndAtAfterOrderByAtAsc(Kind kind, String subject, Instant after);

    @Modifying
    @Query("delete from AuthAttempt a where a.kind = :kind and a.subject = :subject")
    int clear(Kind kind, String subject);

    @Modifying
    @Query("delete from AuthAttempt a where a.at < :before")
    int deleteOlderThan(Instant before);
}
