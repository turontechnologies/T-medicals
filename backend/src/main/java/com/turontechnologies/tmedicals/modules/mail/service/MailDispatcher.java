package com.turontechnologies.tmedicals.modules.mail.service;

import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.mail.entity.OutboxEmail;
import com.turontechnologies.tmedicals.modules.mail.repository.OutboxEmailRepository;
import com.turontechnologies.tmedicals.modules.mail.service.MailService.QueuedEmail;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends queued emails in the background after commit, so a slow mail server never blocks a request, and retries
 * the ones that failed or were never sent (for example because the app stopped first).
 *
 * <p>An email gets {@value #MAX_ATTEMPTS} attempts: the first right after commit, then retries 1, 5, 30, 120, 360
 * and 720 minutes after each failure, about 21 hours in all. Then it is given up on and logged as an error. Each
 * attempt is claimed first, so it is made once even with several instances running.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MailDispatcher {

    static final int MAX_ATTEMPTS = 7;
    private static final List<Duration> WAITS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
            Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6), Duration.ofHours(12));
    private static final int BATCH = 50;

    private final JavaMailSender sender;
    private final OutboxEmailRepository outbox;
    private final OutboxCipher cipher;
    private final AppProperties props;
    private final Clock clock;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void dispatch(QueuedEmail email) {
        Instant now = clock.instant();
        if (outbox.claim(email.id(), 0, now.plus(waitAfter(1))) == 1) {
            attempt(email.id(), email.to(), email.subject(), email.body(), 1);
        }
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void retryDueNow() {
        retryDue(clock.instant());
    }

    /** @return how many emails it tried */
    public int retryDue(Instant now) {
        int tried = 0;
        for (OutboxEmail e : outbox.findDue(now, PageRequest.of(0, BATCH))) {
            int attempt = e.getAttempts() + 1;
            if (outbox.claim(e.getId(), e.getAttempts(), now.plus(waitAfter(attempt))) != 1) continue;
            tried++;
            String body;
            try {
                body = cipher.decrypt(e.getBody());
            } catch (GeneralSecurityException unreadable) {
                log.error("Gave up on email {}: its body can't be decrypted (was JWT_SECRET changed?)", e.getId());
                outbox.giveUp(e.getId(), now);
                continue;
            }
            attempt(e.getId(), e.getRecipient(), e.getSubject(), body, attempt);
        }
        return tried;
    }

    private void attempt(String id, String to, String subject, String body, int attempt) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(props.mail().from());
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        try {
            sender.send(message);
            outbox.markSent(id, clock.instant());
            if (attempt > 1) log.info("Sent email {} on attempt {}", id, attempt);
        } catch (MailException e) {
            if (attempt >= MAX_ATTEMPTS) {
                log.error("Gave up on email {} after {} attempts: {}", id, attempt, e.getMessage());
                outbox.giveUp(id, clock.instant());
            } else {
                log.warn("Could not send email {} (attempt {} of {}), will retry in {}: {}", id, attempt,
                        MAX_ATTEMPTS, waitAfter(attempt), e.getMessage());
                outbox.markFailed(id, clock.instant());
            }
        }
    }

    /** The wait after attempt {@code n} fails. It also limits how long attempt n may run before it's retried. */
    static Duration waitAfter(int n) {
        return WAITS.get(Math.min(n, WAITS.size()) - 1);
    }
}
