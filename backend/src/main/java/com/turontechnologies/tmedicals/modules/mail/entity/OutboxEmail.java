package com.turontechnologies.tmedicals.modules.mail.entity;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;
import org.springframework.data.domain.Persistable;

/**
 * An email that was due and what happened to it. The body is kept only until the email is sent or given up on,
 * and only encrypted (OutboxCipher), because it can hold a sign-in link.
 */
@Entity
@Table(name = "outbox_email")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEmail implements Persistable<String> {

    @Id
    private String id;

    @Column(nullable = false)
    private String recipient;

    @Column(nullable = false)
    private String subject;

    @Column(name = "at", nullable = false)
    private Instant at;

    @Column(name = "sent_at")
    private Instant sentAt;

    /** The last failed attempt. */
    @Column(name = "failed_at")
    private Instant failedAt;

    @Basic(fetch = FetchType.LAZY)
    @Column(name = "body_enc", length = Length.LONG32)
    private byte[] body;

    /** Attempts started, including one in progress. */
    @Column(nullable = false)
    private int attempts;

    /** When the retry job may pick it up. While an attempt runs, this is when it counts as abandoned. */
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "gave_up_at")
    private Instant gaveUpAt;

    @Transient
    private boolean fresh;

    public OutboxEmail(String id, String recipient, String subject, byte[] body, Instant at, Instant firstRetryAt) {
        this.id = id;
        this.recipient = recipient;
        this.subject = subject;
        this.body = body;
        this.at = at;
        this.nextAttemptAt = firstRetryAt;
        this.fresh = true;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }
}
