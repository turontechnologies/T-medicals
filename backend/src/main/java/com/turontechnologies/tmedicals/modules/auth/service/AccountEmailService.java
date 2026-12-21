package com.turontechnologies.tmedicals.modules.auth.service;

import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.auth.entity.AccountToken;
import com.turontechnologies.tmedicals.modules.auth.entity.TokenPurpose;
import com.turontechnologies.tmedicals.modules.auth.repository.AccountTokenRepository;
import com.turontechnologies.tmedicals.modules.mail.service.MailService;
import com.turontechnologies.tmedicals.security.Tokens;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Emails single-use links for setting a password. A new link replaces any earlier one. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class AccountEmailService {

    private final AccountTokenRepository tokens;
    private final MailService mail;
    private final AppProperties props;
    private final Clock clock;

    public void sendInvite(UserKind kind, String userId, String name, String email, String subject) {
        Duration ttl = props.security().inviteTtl();
        String token = issue(kind, userId, TokenPurpose.INVITE, ttl);
        mail.send(email, subject, """
                Hello %s,

                An account has been created for you on T-Medical. Choose a password to get started:

                %s/accept-invite?token=%s

                This link works once and expires in %d days.
                """.formatted(name, props.frontendUrl(), token, ttl.toDays()));
    }

    public void sendPasswordReset(UserKind kind, String userId, String name, String email) {
        Duration ttl = props.security().passwordResetTtl();
        String token = issue(kind, userId, TokenPurpose.RESET, ttl);
        mail.send(email, "Reset your T-Medical password", """
                Hello %s,

                Use this link to choose a new password:

                %s/reset-password?token=%s

                It works once and expires in %d minutes. If you didn’t ask for this, ignore this email.
                """.formatted(name, props.frontendUrl(), token, ttl.toMinutes()));
    }

    private String issue(UserKind kind, String userId, TokenPurpose purpose, Duration ttl) {
        Instant now = clock.instant();
        tokens.retireAll(kind, userId, now);
        String token = Tokens.random();
        tokens.save(new AccountToken(
                UUID.randomUUID().toString(), kind, userId, purpose, Tokens.hash(token), now, now.plus(ttl), null));
        return token;
    }
}
