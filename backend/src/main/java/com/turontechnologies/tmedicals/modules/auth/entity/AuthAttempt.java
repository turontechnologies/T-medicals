package com.turontechnologies.tmedicals.modules.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One failed sign-in or one password-reset request, counted by SignInLimiter. Deleted after a day. */
@Entity
@Table(name = "auth_attempt")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthAttempt {

    public enum Kind { LOGIN_FAILED, RESET_REQUESTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    /** {@code email:<address>} or {@code ip:<address>}. */
    @Column(nullable = false, length = 260)
    private String subject;

    @Column(nullable = false)
    private Instant at;

    public AuthAttempt(Kind kind, String subject, Instant at) {
        this.kind = kind;
        this.subject = subject;
        this.at = at;
    }
}
