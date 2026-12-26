package com.turontechnologies.tmedicals.modules.notifications.repository;

import com.turontechnologies.tmedicals.modules.notifications.entity.Notification;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, String> {

    Optional<Notification> findByIdAndRecipientId(String id, String recipientId);

    long countByRecipientIdAndReadAtIsNull(String recipientId);

    /** Newest first. {@code unreadOnly} and {@code type} narrow the list when set. */
    @Query("""
            select n from Notification n
            where n.recipientId = :recipientId
              and (:unreadOnly = false or n.readAt is null)
              and (:type is null or n.type = :type)
            order by n.at desc, n.id desc""")
    Page<Notification> list(String recipientId, boolean unreadOnly, NotificationType type, Pageable page);

    @Query("select distinct n.type from Notification n where n.recipientId = :recipientId")
    List<NotificationType> types(String recipientId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Notification n set n.readAt = :at where n.recipientId = :recipientId and n.readAt is null")
    int markAllRead(String recipientId, Instant at);
}
