package com.turontechnologies.tmedicals.modules.auth.service;

import com.turontechnologies.tmedicals.common.exception.TooManyRequestsException;
import com.turontechnologies.tmedicals.modules.auth.entity.AuthAttempt;
import com.turontechnologies.tmedicals.modules.auth.entity.AuthAttempt.Kind;
import com.turontechnologies.tmedicals.modules.auth.repository.AuthAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Slows down password guessing and reset-email floods (contract §3.1, §3.7).
 *
 * <ul>
 *   <li>Sign-in: 5 failures for one email, or 20 from one address, within 15 minutes block further tries for that
 *       email or address until the oldest failure is 15 minutes old. A successful sign-in clears the email's count.
 *   <li>Forgot password: 3 requests for one email, or 10 from one address, per hour.
 * </ul>
 *
 * Limits apply whether or not the email has an account, so a 429 never reveals which accounts exist. Counts are
 * kept in the database, so they hold across restarts and across instances. Each call runs in its own transaction:
 * a failed sign-in rolls back AuthService's transaction, and the failure must still be counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignInLimiter {

    static final int EMAIL_FAILURES = 5;
    static final int ADDRESS_FAILURES = 20;
    static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    static final int EMAIL_RESETS = 3;
    static final int ADDRESS_RESETS = 10;
    static final Duration RESET_WINDOW = Duration.ofHours(1);

    private final AuthAttemptRepository attempts;
    private final Clock clock;

    /** Throws 429 if this email or address has failed too often. */
    @Transactional(readOnly = true)
    public void checkLogin(String email, String address) {
        Instant now = clock.instant();
        refuseIfOver(Kind.LOGIN_FAILED, email(email), EMAIL_FAILURES, FAILURE_WINDOW, now, "sign-in attempts");
        refuseIfOver(Kind.LOGIN_FAILED, ip(address), ADDRESS_FAILURES, FAILURE_WINDOW, now, "sign-in attempts");
    }

    @Transactional
    public void loginFailed(String email, String address) {
        Instant now = clock.instant();
        attempts.save(new AuthAttempt(Kind.LOGIN_FAILED, email(email), now));
        attempts.save(new AuthAttempt(Kind.LOGIN_FAILED, ip(address), now));
        if (attempts.countByKindAndSubjectAndAtAfter(Kind.LOGIN_FAILED, email(email), now.minus(FAILURE_WINDOW))
                == EMAIL_FAILURES) {
            log.warn("Sign-in blocked for 15 minutes after {} failures for one email, last from {}", EMAIL_FAILURES,
                    address);
        }
    }

    @Transactional
    public void loginSucceeded(String email) {
        attempts.clear(Kind.LOGIN_FAILED, email(email));
    }

    /** Counts a forgot-password request, or throws 429 without counting it. */
    @Transactional
    public void resetRequested(String email, String address) {
        Instant now = clock.instant();
        refuseIfOver(Kind.RESET_REQUESTED, email(email), EMAIL_RESETS, RESET_WINDOW, now, "password reset requests");
        refuseIfOver(Kind.RESET_REQUESTED, ip(address), ADDRESS_RESETS, RESET_WINDOW, now, "password reset requests");
        attempts.save(new AuthAttempt(Kind.RESET_REQUESTED, email(email), now));
        attempts.save(new AuthAttempt(Kind.RESET_REQUESTED, ip(address), now));
    }

    /** For the nightly cleanup. Nothing older than a day affects a limit. */
    @Transactional
    public int deleteOlderThan(Instant before) {
        return attempts.deleteOlderThan(before);
    }

    private void refuseIfOver(Kind kind, String subject, int max, Duration window, Instant now, String what) {
        Instant since = now.minus(window);
        if (attempts.countByKindAndSubjectAndAtAfter(kind, subject, since) < max) return;
        Instant oldest = attempts.findFirstByKindAndSubjectAndAtAfterOrderByAtAsc(kind, subject, since)
                .map(AuthAttempt::getAt).orElse(now);
        long seconds = Math.max(1, Duration.between(now, oldest.plus(window)).toSeconds());
        long minutes = Math.max(1, (seconds + 59) / 60);
        throw new TooManyRequestsException(
                "Too many %s. Try again in %d minute%s.".formatted(what, minutes, minutes == 1 ? "" : "s"), seconds);
    }

    private static String email(String email) {
        return "email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }

    private static String ip(String address) {
        return "ip:" + (address == null ? "unknown" : address);
    }
}
