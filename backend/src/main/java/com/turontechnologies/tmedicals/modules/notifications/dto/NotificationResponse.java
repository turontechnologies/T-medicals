package com.turontechnologies.tmedicals.modules.notifications.dto;

import com.turontechnologies.tmedicals.modules.notifications.entity.Notification;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import java.time.Instant;

/** {@code Notification} in the contract (§14). {@code link} is left out when there is none. */
public record NotificationResponse(
        String id, NotificationType type, String text, NotificationLink link, Instant at, boolean read, boolean email) {

    public static NotificationResponse of(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getText(),
                n.getLinkType() == null ? null : new NotificationLink(n.getLinkType(), n.getLinkId()), n.getAt(),
                n.isRead(), n.isEmailed());
    }
}
