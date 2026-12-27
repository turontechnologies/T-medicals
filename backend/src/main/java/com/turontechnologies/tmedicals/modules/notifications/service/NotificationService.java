package com.turontechnologies.tmedicals.modules.notifications.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.notifications.dto.NotificationPage;
import com.turontechnologies.tmedicals.modules.notifications.dto.NotificationResponse;
import com.turontechnologies.tmedicals.modules.notifications.dto.UnreadCount;
import com.turontechnologies.tmedicals.modules.notifications.entity.Notification;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import com.turontechnologies.tmedicals.modules.notifications.repository.NotificationRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import java.util.Arrays;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in person's own notifications (contract §14.1–14.4). Nobody sees anyone else's. */
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {

    private final NotificationRepository notifications;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    @Transactional(readOnly = true)
    public NotificationPage list(String show, String type, int page, int size) {
        String me = currentUser.get().id();
        boolean unreadOnly = switch (show == null ? "all" : show) {
            case "all" -> false;
            case "unread" -> true;
            default -> throw new BadRequestException("Choose all or unread.");
        };
        NotificationType t = type == null || type.isBlank() ? null : Arrays.stream(NotificationType.values())
                .filter(x -> x.label().equals(type))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("Choose consult, pharmacy, lab, bill, roster or other."));
        var result = notifications.list(me, unreadOnly, t, PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100)))
                .map(NotificationResponse::of);
        return NotificationPage.of(PageResponse.from(result), notifications.countByRecipientIdAndReadAtIsNull(me),
                notifications.types(me).stream().sorted(Comparator.comparing(NotificationType::ordinal)).toList());
    }

    @Transactional(readOnly = true)
    public UnreadCount unread() {
        return new UnreadCount(notifications.countByRecipientIdAndReadAtIsNull(currentUser.get().id()));
    }

    public UnreadCount read(String id) {
        String me = currentUser.get().id();
        Notification n = notifications.findByIdAndRecipientId(id, me)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        n.markRead(calendar.now());
        notifications.flush();
        return new UnreadCount(notifications.countByRecipientIdAndReadAtIsNull(me));
    }

    public UnreadCount readAll() {
        String me = currentUser.get().id();
        notifications.markAllRead(me, calendar.now());
        return new UnreadCount(notifications.countByRecipientIdAndReadAtIsNull(me));
    }
}
