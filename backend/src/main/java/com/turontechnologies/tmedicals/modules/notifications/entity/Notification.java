package com.turontechnologies.tmedicals.modules.notifications.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** {@code Notification} in domain.ts: one message for one person. */
@Entity
@Table(name = "notification")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification extends StringIdEntity {

    @Column(name = "hospital_id", updatable = false)
    private String hospitalId;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private String recipientId;

    @Column(nullable = false, updatable = false)
    private NotificationType type;

    @Column(nullable = false, updatable = false, length = 500)
    private String text;

    @Column(name = "link_type", updatable = false, length = 30)
    private String linkType;

    @Column(name = "link_id", updatable = false)
    private String linkId;

    @Column(nullable = false, updatable = false)
    private Instant at;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(nullable = false, updatable = false)
    private boolean emailed;

    public Notification(
            String id, String hospitalId, String recipientId, NotificationType type, String text, String linkType,
            String linkId, Instant at, boolean emailed) {
        setId(id);
        this.hospitalId = hospitalId;
        this.recipientId = recipientId;
        this.type = type;
        this.text = text.length() > 500 ? text.substring(0, 500) : text;
        this.linkType = linkType;
        this.linkId = linkId;
        this.at = at;
        this.emailed = emailed;
    }

    public boolean isRead() {
        return readAt != null;
    }

    public void markRead(Instant at) {
        if (readAt == null) readAt = at;
    }
}
