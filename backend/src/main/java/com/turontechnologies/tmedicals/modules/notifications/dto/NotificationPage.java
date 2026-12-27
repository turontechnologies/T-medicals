package com.turontechnologies.tmedicals.modules.notifications.dto;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import java.util.List;

/** A page of notifications, plus the unread count and the types present (for the filter). */
public record NotificationPage(
        List<NotificationResponse> content, int page, int size, long totalElements, int totalPages, boolean last,
        long unread, List<NotificationType> types) {

    public static NotificationPage of(PageResponse<NotificationResponse> p, long unread, List<NotificationType> types) {
        return new NotificationPage(p.content(), p.page(), p.size(), p.totalElements(), p.totalPages(), p.last(), unread,
                types);
    }
}
