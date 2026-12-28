package com.turontechnologies.tmedicals.modules.auth.repository;

import com.turontechnologies.tmedicals.modules.auth.entity.AccountToken;
import com.turontechnologies.tmedicals.modules.auth.entity.TokenPurpose;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AccountTokenRepository extends JpaRepository<AccountToken, String> {

    Optional<AccountToken> findByTokenHashAndPurpose(String tokenHash, TokenPurpose purpose);

    /** Returns 0 if the link was already used or has expired, even when two requests race. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AccountToken t set t.usedAt = :now where t.id = :id and t.usedAt is null and t.expiresAt > :now")
    int use(String id, Instant now);

    /** Older links stop working when a newer one is sent. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update AccountToken t set t.usedAt = :now
            where t.userKind = :kind and t.userId = :userId and t.usedAt is null
            """)
    void retireAll(UserKind kind, String userId, Instant now);

    /** Links that can no longer be used: expired or used before {@code before}. */
    @Modifying
    @Query("delete from AccountToken t where t.expiresAt < :before or t.usedAt < :before")
    int deleteDeadBefore(Instant before);
}
