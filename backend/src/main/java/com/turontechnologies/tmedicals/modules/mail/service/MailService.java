package com.turontechnologies.tmedicals.modules.mail.service;

import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.mail.entity.OutboxEmail;
import com.turontechnologies.tmedicals.modules.mail.repository.OutboxEmailRepository;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Queues an email. It goes out only if the surrounding transaction commits. */
@Service
@RequiredArgsConstructor
public class MailService {

    private final OutboxEmailRepository outbox;
    private final IdGenerator ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final OutboxCipher cipher;

    /** How long the dispatcher has to take an email before the retry job may send it instead. */
    static final Duration DISPATCH_GRACE = Duration.ofMinutes(2);

    @Transactional(propagation = Propagation.MANDATORY)
    public void send(String to, String subject, String body) {
        String id = ids.next(IdSequence.EMAIL);
        var now = clock.instant();
        outbox.save(new OutboxEmail(id, to, subject, cipher.encrypt(body), now, now.plus(DISPATCH_GRACE)));
        events.publishEvent(new QueuedEmail(id, to, subject, body));
    }

    /** toString leaves out the body, which can hold a sign-in link. */
    record QueuedEmail(String id, String to, String subject, String body) {
        @Override
        public String toString() {
            return "QueuedEmail[" + id + "]";
        }
    }
}
