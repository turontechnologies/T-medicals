package com.turontechnologies.tmedicals.modules.mail.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/** A record that an email was due and what happened to it. The body is never stored. */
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

    @Column(name = "failed_at")
    private Instant failedAt;

    @Transient
    private boolean fresh;

    public OutboxEmail(String id, String recipient, String subject, Instant at) {
        this.id = id;
        this.recipient = recipient;
        this.subject = subject;
        this.at = at;
        this.fresh = true;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }
}
