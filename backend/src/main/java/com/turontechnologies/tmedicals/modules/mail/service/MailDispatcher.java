package com.turontechnologies.tmedicals.modules.mail.service;

import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.mail.repository.OutboxEmailRepository;
import com.turontechnologies.tmedicals.modules.mail.service.MailService.QueuedEmail;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends queued emails in the background after commit, so a slow mail server never blocks a request. */
@Slf4j
@Component
@RequiredArgsConstructor
class MailDispatcher {

    private final JavaMailSender sender;
    private final OutboxEmailRepository outbox;
    private final AppProperties props;
    private final Clock clock;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void dispatch(QueuedEmail email) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(props.mail().from());
        message.setTo(email.to());
        message.setSubject(email.subject());
        message.setText(email.body());
        try {
            sender.send(message);
            outbox.markSent(email.id(), clock.instant());
        } catch (MailException e) {
            log.error("Could not send email {}: {}", email.id(), e.getMessage());
            outbox.markFailed(email.id(), clock.instant());
        }
    }
}
