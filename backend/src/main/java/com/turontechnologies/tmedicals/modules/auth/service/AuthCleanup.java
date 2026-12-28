package com.turontechnologies.tmedicals.modules.auth.service;

import com.turontechnologies.tmedicals.modules.auth.repository.AccountTokenRepository;
import com.turontechnologies.tmedicals.modules.auth.repository.AuthSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes what sign-in no longer needs, every night at 03:30 Lagos time: sessions that expired or were signed out,
 * invite and reset links that expired or were used, and sign-in limit counts. Each is kept a day after it stops
 * mattering. Running it twice, or on two instances at once, is harmless.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthCleanup {

    static final Duration KEEP = Duration.ofDays(1);

    private final AuthSessionRepository sessions;
    private final AccountTokenRepository tokens;
    private final SignInLimiter limiter;
    private final Clock clock;

    public record Removed(int sessions, int links, int attempts) {}

    @Scheduled(cron = "0 30 3 * * *", zone = "Africa/Lagos")
    public void runNightly() {
        Removed r = cleanUp(clock.instant());
        log.info("Nightly cleanup removed {} sessions, {} links and {} sign-in limit counts", r.sessions(), r.links(),
                r.attempts());
    }

    @Transactional
    public Removed cleanUp(Instant now) {
        Instant before = now.minus(KEEP);
        return new Removed(sessions.deleteEndedBefore(before), tokens.deleteDeadBefore(before),
                limiter.deleteOlderThan(before));
    }
}
