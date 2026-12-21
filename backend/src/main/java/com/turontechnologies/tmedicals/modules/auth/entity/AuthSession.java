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

/** One sign-in on one device. Holds the hash of the only refresh token that still works. */
@Entity
@Table(name = "auth_session")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AuthSession {

    @Id
    private String id;

    @Column(name = "user_kind", nullable = false)
    private UserKind userKind;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "refresh_hash", nullable = false)
    private String refreshHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
