package com.turontechnologies.tmedicals.modules.notifications.service;

import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.mail.service.MailService;
import com.turontechnologies.tmedicals.modules.notifications.entity.Notification;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import com.turontechnologies.tmedicals.modules.notifications.repository.NotificationRepository;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory.Contact;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends in-app notifications, and emails where the contract says so (§14). Other modules call it
 * inside their own transaction, so a notification exists only if the change it reports was saved.
 * Only active staff of the hospital receive them.
 */
@Service
@RequiredArgsConstructor
public class Notifier {

    private final NotificationRepository notifications;
    private final StaffDirectory staff;
    private final MailService mail;
    private final IdGenerator ids;
    private final HospitalCalendar calendar;
    private final CurrentUser currentUser;
    private final AppProperties props;

    /** To these people (ignoring any who are inactive or elsewhere). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void toStaff(String hospitalId, Collection<String> staffIds, NotificationType type, String text,
            NotificationLink link, boolean email) {
        List<String> wanted = staffIds.stream().filter(Objects::nonNull).distinct().toList();
        send(hospitalId, staff.contacts(hospitalId, wanted), type, text, link, email);
    }

    /**
     * To everyone whose role has at least {@code level} in {@code module}. The person whose action
     * caused it isn't told about their own action.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void toTeam(String hospitalId, Module module, int level, NotificationType type, String text,
            NotificationLink link, boolean email) {
        String me = currentUser.find().map(AuthenticatedUser::id).orElse(null);
        send(hospitalId, staff.team(hospitalId, module, level).stream().filter(c -> !c.id().equals(me)).toList(),
                type, text, link, email);
    }

    private void send(String hospitalId, List<Contact> to, NotificationType type, String text, NotificationLink link,
            boolean email) {
        Instant now = calendar.now();
        for (Contact c : to) {
            boolean emailed = email && c.email() != null && !c.email().isBlank();
            notifications.save(new Notification(ids.next(IdSequence.NOTIFICATION), hospitalId, c.id(), type, text,
                    link == null ? null : link.type(), link == null ? null : link.id(), now, emailed));
            if (emailed) {
                String open = props.frontendUrl() + (link == null ? "/notifications" : link.path());
                mail.send(c.email(), text, """
                        %s

                        Open it in T-Medical: %s

                        You get this email because of your role in T-Medical.""".formatted(text, open));
            }
        }
    }
}
