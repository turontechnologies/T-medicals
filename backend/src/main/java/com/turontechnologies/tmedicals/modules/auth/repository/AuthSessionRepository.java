package com.turontechnologies.tmedicals.modules.auth.repository;

import com.turontechnologies.tmedicals.modules.auth.entity.AuthSession;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {

    @Query("""
            select count(s) > 0 from AuthSession s
            where s.id = :id and s.userKind = :kind and s.userId = :userId
              and s.revokedAt is null and s.expiresAt > :now
            """)
    boolean isLive(String id, UserKind kind, String userId, Instant now);

    /** Swaps the refresh token in one statement, so only one of two simultaneous refreshes can win. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update AuthSession s set s.refreshHash = :newHash, s.expiresAt = :expiresAt
            where s.id = :id and s.refreshHash = :oldHash and s.revokedAt is null and s.expiresAt > :now
            """)
    int rotate(String id, String oldHash, String newHash, Instant expiresAt, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AuthSession s set s.revokedAt = :now where s.id = :id and s.revokedAt is null")
    void revoke(String id, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update AuthSession s set s.revokedAt = :now
            where s.userKind = :kind and s.userId = :userId and s.revokedAt is null
            """)
    void revokeAll(UserKind kind, String userId, Instant now);

    /** Sessions that can no longer be used: expired or signed out before {@code before}. */
    @Modifying
    @Query("delete from AuthSession s where s.expiresAt < :before or s.revokedAt < :before")
    int deleteEndedBefore(Instant before);
}
