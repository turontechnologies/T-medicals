package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.auth.entity.AuthSession;
import com.turontechnologies.tmedicals.modules.auth.repository.AccountTokenRepository;
import com.turontechnologies.tmedicals.modules.auth.repository.AuthSessionRepository;
import com.turontechnologies.tmedicals.modules.auth.service.AuthCleanup;
import com.turontechnologies.tmedicals.modules.mail.entity.OutboxEmail;
import com.turontechnologies.tmedicals.modules.mail.repository.OutboxEmailRepository;
import com.turontechnologies.tmedicals.modules.mail.service.MailDispatcher;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.ResultActions;

/** Sign-in limits (contract §3.1, §3.7), email retries and the nightly cleanup. */
class SecurityHardeningTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired OutboxEmailRepository outbox;
    @Autowired MailDispatcher dispatcher;
    @Autowired AuthCleanup cleanup;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccountTokenRepository tokens;

    /* ---------- Sign-in limits ---------- */

    @Test
    void fiveWrongPasswordsBlockTheEmailEvenWithTheRightOne() throws Exception {
        String email = account();
        String ip = address();
        for (int i = 0; i < 5; i++) login(email, "wrong password", ip).andExpect(status().isUnauthorized());

        login(email, PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Too many sign-in attempts. Try again in 15 minutes."));
        // From another address too: the limit is on the email
        login(email, PASSWORD, address()).andExpect(status().isTooManyRequests());
        // Other people at the same address are unaffected
        login(account(), PASSWORD, ip).andExpect(status().isOk());
    }

    @Test
    void anEmailWithNoAccountIsLimitedTheSameWay() throws Exception {
        String ghost = "ghost%d@nowhere.test".formatted(SEQ.incrementAndGet());
        String ip = address();
        for (int i = 0; i < 5; i++) login(ghost, "anything at all", ip).andExpect(status().isUnauthorized());
        login(ghost, "anything at all", ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void signingInClearsTheEmailsFailures() throws Exception {
        String email = account();
        String ip = address();
        for (int i = 0; i < 4; i++) login(email, "wrong password", ip).andExpect(status().isUnauthorized());
        login(email, PASSWORD, ip).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) login(email, "wrong password", ip).andExpect(status().isUnauthorized());
        login(email, PASSWORD, ip).andExpect(status().isOk());
    }

    @Test
    void twentyFailuresFromOneAddressBlockThatAddress() throws Exception {
        String ip = address();
        for (int i = 0; i < 20; i++) {
            login("guess%d-%d@nowhere.test".formatted(SEQ.get(), i), "wrong", ip).andExpect(status().isUnauthorized());
        }
        String email = account();
        login(email, PASSWORD, ip).andExpect(status().isTooManyRequests());
        login(email, PASSWORD, address()).andExpect(status().isOk());
    }

    @Test
    void threeResetRequestsPerEmailPerHour() throws Exception {
        String email = account();
        String ip = address();
        for (int i = 0; i < 3; i++) forgot(email, ip).andExpect(status().isOk());
        forgot(email, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message").value("Too many password reset requests. Try again in 60 minutes."));
        // Same for an email with no account, so the limit never reveals which accounts exist
        String ghost = "ghost%d@nowhere.test".formatted(SEQ.incrementAndGet());
        for (int i = 0; i < 3; i++) forgot(ghost, ip).andExpect(status().isOk());
        forgot(ghost, ip).andExpect(status().isTooManyRequests());
        settle(email, 3);
    }

    @Test
    void tenResetRequestsPerAddressPerHour() throws Exception {
        String ip = address();
        for (int i = 0; i < 10; i++) {
            forgot("reset%d-%d@nowhere.test".formatted(SEQ.get(), i), ip).andExpect(status().isOk());
        }
        forgot("one-more@nowhere.test", ip).andExpect(status().isTooManyRequests());
        forgot("one-more@nowhere.test", address()).andExpect(status().isOk());
    }

    /* ---------- Email retries ---------- */

    @Test
    void aFailedEmailIsRetriedAndItsBodyDeletedOnceSent() throws Exception {
        doThrow(new MailSendException("mail server down")).doNothing()
                .when(mailSender).send(any(SimpleMailMessage.class));
        String email = account();
        forgot(email, address()).andExpect(status().isOk());

        OutboxEmail failed = await(email, e -> e.getFailedAt() != null);
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getSentAt()).isNull();
        assertThat(failed.getBody()).isNotEmpty();
        assertThat(new String(failed.getBody(), java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("reset");

        // Not due yet: the first retry waits a minute
        assertThat(dispatcher.retryDue(Instant.now())).isZero();
        assertThat(dispatcher.retryDue(Instant.now().plus(Duration.ofMinutes(2)))).isEqualTo(1);

        OutboxEmail sent = only(email);
        assertThat(sent.getSentAt()).isNotNull();
        assertThat(sent.getAttempts()).isEqualTo(2);
        assertThat(sent.getBody()).isNull();
        verify(mailSender, times(2)).send(argThat((SimpleMailMessage m) ->
                m.getTo()[0].equals(email) && m.getText().contains("/reset-password?token=")));
    }

    @Test
    void anEmailIsGivenUpOnAfterSevenAttempts() throws Exception {
        doThrow(new MailSendException("mail server down")).when(mailSender).send(any(SimpleMailMessage.class));
        String email = account();
        forgot(email, address()).andExpect(status().isOk());
        await(email, e -> e.getFailedAt() != null);

        Instant now = Instant.now();
        for (int day = 1; day <= 6; day++) dispatcher.retryDue(now.plus(Duration.ofDays(day)));

        OutboxEmail gaveUp = only(email);
        assertThat(gaveUp.getAttempts()).isEqualTo(7);
        assertThat(gaveUp.getGaveUpAt()).isNotNull();
        assertThat(gaveUp.getSentAt()).isNull();
        assertThat(gaveUp.getBody()).isNull();
        verify(mailSender, times(7)).send(argThat((SimpleMailMessage m) -> m.getTo()[0].equals(email)));
        // Nothing more is tried
        dispatcher.retryDue(now.plus(Duration.ofDays(30)));
        verify(mailSender, times(7)).send(argThat((SimpleMailMessage m) -> m.getTo()[0].equals(email)));
    }

    @Test
    void anEmailThatWasNeverSentIsPickedUpAndOneThatCantBeReadIsGivenUp() {
        Instant now = Instant.now();
        String id = "EM-T%d".formatted(SEQ.incrementAndGet());
        outbox.save(new OutboxEmail(id, "stranded@nowhere.test", "Stranded", new byte[40], now, now));

        assertThat(dispatcher.retryDue(now.plus(Duration.ofMinutes(1)))).isGreaterThanOrEqualTo(1);
        OutboxEmail e = outbox.findById(id).orElseThrow();
        assertThat(e.getAttempts()).isEqualTo(1);
        assertThat(e.getGaveUpAt()).isNotNull();
        assertThat(e.getBody()).isNull();
    }

    /* ---------- Nightly cleanup ---------- */

    @Test
    void cleanupDeletesEndedSessionsUsedOrExpiredLinksAndOldCounts() throws Exception {
        String email = account();
        String ip = address();
        String signedOut = data(login(email, PASSWORD, ip).andExpect(status().isOk())).get("accessToken").asString();
        send(post(API + "/auth/logout"), signedOut, null).andExpect(status().isOk());
        String active = data(login(email, PASSWORD, ip).andExpect(status().isOk())).get("accessToken").asString();
        login(email, "wrong password", ip).andExpect(status().isUnauthorized());
        forgot(email, ip).andExpect(status().isOk()); // a reset link, valid for an hour
        settle(email, 1);
        String userId = superAdmins.findByEmail(email).orElseThrow().getId();
        assertThat(sessionsOf(userId)).hasSize(2);
        assertThat(tokens.findAll()).anyMatch(t -> t.getUserId().equals(userId));

        AuthCleanup.Removed removed = cleanup.cleanUp(Instant.now().plus(Duration.ofDays(2)));

        assertThat(removed.sessions()).isGreaterThanOrEqualTo(1);
        assertThat(removed.links()).isGreaterThanOrEqualTo(1);
        assertThat(removed.attempts()).isGreaterThanOrEqualTo(2);
        assertThat(sessionsOf(userId)).singleElement().satisfies(s -> assertThat(s.getRevokedAt()).isNull());
        assertThat(tokens.findAll()).noneMatch(t -> t.getUserId().equals(userId));
        send(get(API + "/auth/me"), active, null).andExpect(status().isOk());
    }

    /* ---------- Helpers ---------- */

    /** A new platform admin with a password. */
    private String account() {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-H" + k, "Hardening " + k, null, false, Map.of(PlatformArea.DASHBOARD, 1)));
        SuperAdmin a = new SuperAdmin("SA-H" + k, "Hardening " + k, "harden%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return superAdmins.save(a).getEmail();
    }

    /** Each test signs in from its own addresses, so the per-address limits don't carry over between tests. */
    private static String address() {
        int k = SEQ.incrementAndGet();
        return "10.77.%d.%d".formatted(k / 250, k % 250 + 1);
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return send(post(API + "/auth/login").with(r -> { r.setRemoteAddr(ip); return r; }), null,
                Map.of("email", email, "password", password));
    }

    private ResultActions forgot(String email, String ip) throws Exception {
        return send(post(API + "/auth/forgot-password").with(r -> { r.setRemoteAddr(ip); return r; }), null,
                Map.of("email", email));
    }

    private OutboxEmail only(String recipient) {
        List<OutboxEmail> mine = outbox.findAll().stream().filter(e -> e.getRecipient().equals(recipient)).toList();
        assertThat(mine).hasSize(1);
        return mine.getFirst();
    }

    /** Waits for the background dispatcher. */
    private OutboxEmail await(String recipient, Predicate<OutboxEmail> done) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            var found = outbox.findAll().stream().filter(e -> e.getRecipient().equals(recipient)).filter(done).findFirst();
            if (found.isPresent()) return found.get();
            Thread.sleep(50);
        }
        throw new AssertionError("The email to " + recipient + " was never tried");
    }

    /** Waits until the background dispatcher has tried every email to this address, so none lands in a later test. */
    private void settle(String recipient, int count) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            List<OutboxEmail> mine = outbox.findAll().stream().filter(e -> e.getRecipient().equals(recipient)).toList();
            if (mine.size() == count && mine.stream().allMatch(e -> e.getSentAt() != null || e.getFailedAt() != null)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("The emails to " + recipient + " were never all tried");
    }

    private List<AuthSession> sessionsOf(String userId) {
        return sessions.findAll().stream().filter(s -> s.getUserId().equals(userId)).toList();
    }
}
