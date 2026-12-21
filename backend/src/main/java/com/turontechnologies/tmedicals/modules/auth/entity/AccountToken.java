package com.turontechnologies.tmedicals.modules.auth.entity;

import com.turontechnologies.tmedicals.security.UserKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A single-use emailed link, for accepting an invitation or resetting a password. */
@Entity
@Table(name = "account_token")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AccountToken {

    @Id
    private String id;

    @Column(name = "user_kind", nullable = false)
    private UserKind userKind;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(nullable = false)
    private TokenPurpose purpose;

    @Column(name = "token_hash", nullable = false)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;
}
