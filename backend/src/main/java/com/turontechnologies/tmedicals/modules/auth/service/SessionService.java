package com.turontechnologies.tmedicals.modules.auth.service;

import com.turontechnologies.tmedicals.common.exception.ApiException;
import com.turontechnologies.tmedicals.common.exception.UnauthorizedException;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.auth.account.Account;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.auth.dto.TokenPair;
import com.turontechnologies.tmedicals.modules.auth.entity.AuthSession;
import com.turontechnologies.tmedicals.modules.auth.repository.AuthSessionRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.PrincipalLoader;
import com.turontechnologies.tmedicals.security.Tokens;
import com.turontechnologies.tmedicals.security.UserKind;
import com.turontechnologies.tmedicals.security.jwt.JwtService;
import com.turontechnologies.tmedicals.security.jwt.JwtService.AccessClaims;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sessions and their tokens. A refresh token is {@code <session id>.<secret>} and works once: each
 * refresh replaces it. Presenting an old one means it was copied, so the whole session ends.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SessionService implements PrincipalLoader {

    private static final String ENDED = "Your session has ended. Sign in again.";

    private final AuthSessionRepository sessions;
    private final AccountDirectory accounts;
    private final JwtService jwt;
    private final AppProperties props;
    private final Clock clock;

    public TokenPair start(Account account) {
        Instant now = clock.instant();
        String id = UUID.randomUUID().toString();
        String secret = Tokens.random();
        sessions.save(new AuthSession(
                id, account.kind(), account.id(), Tokens.hash(secret), now, refreshExpiry(now), null));
        return pair(account, id, secret);
    }

    /** Keeps the revocation when it throws, which a normal rollback would undo. */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenPair refresh(String refreshToken) {
        int dot = refreshToken.indexOf('.');
        if (dot < 1) throw new UnauthorizedException(ENDED);
        String id = refreshToken.substring(0, dot);
        AuthSession session = sessions.findById(id).orElseThrow(() -> new UnauthorizedException(ENDED));

        Instant now = clock.instant();
        String secret = Tokens.random();
        String oldHash = Tokens.hash(refreshToken.substring(dot + 1));
        if (sessions.rotate(id, oldHash, Tokens.hash(secret), refreshExpiry(now), now) == 0) {
            sessions.revoke(id, now);
            throw new UnauthorizedException(ENDED);
        }
        Account account = accounts.of(session.getUserKind())
                .findById(session.getUserId())
                .filter(Account::canSignIn)
                .orElse(null);
        if (account == null) {
            sessions.revoke(id, now);
            throw new UnauthorizedException(ENDED);
        }
        return pair(account, id, secret);
    }

    public void end(String sessionId) {
        sessions.revoke(sessionId, clock.instant());
    }

    public void endAll(UserKind kind, String userId) {
        sessions.revokeAll(kind, userId, clock.instant());
    }

    /** Runs on every request, so signing out, disabling or suspending takes effect immediately. */
    @Override
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> load(AccessClaims claims) {
        if (!sessions.isLive(claims.sessionId(), claims.kind(), claims.userId(), clock.instant())) {
            return Optional.empty();
        }
        var provider = accounts.of(claims.kind());
        return provider.findById(claims.userId())
                .filter(Account::canSignIn)
                .map(a -> provider.principal(a.id(), claims.sessionId()));
    }

    private TokenPair pair(Account account, String sessionId, String secret) {
        return new TokenPair(
                jwt.issue(account.id(), account.kind(), account.hospitalId(), sessionId), sessionId + "." + secret);
    }

    private Instant refreshExpiry(Instant now) {
        return now.plus(props.security().jwt().refreshTokenTtl());
    }
}
