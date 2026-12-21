package com.turontechnologies.tmedicals.modules.auth.service;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.UnauthorizedException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.account.Account;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.auth.account.AccountProvider;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.auth.dto.LoginResponse;
import com.turontechnologies.tmedicals.modules.auth.dto.TokenPair;
import com.turontechnologies.tmedicals.modules.auth.entity.AccountToken;
import com.turontechnologies.tmedicals.modules.auth.entity.TokenPurpose;
import com.turontechnologies.tmedicals.modules.auth.repository.AccountTokenRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Tokens;
import com.turontechnologies.tmedicals.security.UserKind;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AuthService {

    private static final String LINK_DEAD = "This link has expired or was already used. Ask for a new one.";
    /** BCrypt ignores anything past 72 bytes, so longer passwords are refused instead of cut short. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final AccountDirectory accounts;
    private final SessionService sessions;
    private final AccountEmailService accountEmails;
    private final AccountTokenRepository tokens;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final String decoyHash;

    public AuthService(
            AccountDirectory accounts, SessionService sessions, AccountEmailService accountEmails,
            AccountTokenRepository tokens, AuditService audit, CurrentUser currentUser, PasswordEncoder passwords,
            Clock clock) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.accountEmails = accountEmails;
        this.tokens = tokens;
        this.audit = audit;
        this.currentUser = currentUser;
        this.passwords = passwords;
        this.clock = clock;
        this.decoyHash = passwords.encode("no account has this password");
    }

    /** Says why someone is blocked only after the right password, so it can't be used to find accounts. */
    public LoginResponse login(String email, String password) {
        Account account = accounts.findByEmail(normalise(email)).orElse(null);
        String hash = account == null || account.passwordHash() == null ? null : account.passwordHash();
        // Always do the slow comparison, so response time doesn't reveal which emails exist
        boolean matches = !tooLong(password) && passwords.matches(password, hash == null ? decoyHash : hash);
        if (hash == null || !matches) throw new UnauthorizedException("That email or password isn’t right.");

        if (account.status() != AccountStatus.ACTIVE) {
            throw new ForbiddenException("Your account is disabled. Ask your admin for help.");
        }
        if (!account.workspaceActive()) {
            throw new ForbiddenException("Your hospital’s T-Medical workspace isn’t active. Contact T-Medical support.");
        }
        AccountProvider provider = accounts.of(account.kind());
        provider.signedIn(account.id(), clock.instant());
        TokenPair pair = sessions.start(account);
        audit.recordAs(account.actor(), account.hospitalId(), "Signed in", "User", account.id(), List.of());
        return new LoginResponse(pair.accessToken(), pair.refreshToken(), provider.describe(account.id()));
    }

    public void logout() {
        AuthenticatedUser user = currentUser.get();
        sessions.end(user.sessionId());
        audit.record(user.hospitalId(), "Signed out", "User", user.id(), List.of());
    }

    @Transactional(readOnly = true)
    public Object me() {
        AuthenticatedUser user = currentUser.get();
        return accounts.of(user.kind()).describe(user.id());
    }

    public void acceptInvite(String token, String password) {
        setPassword(token, TokenPurpose.INVITE, password, "Account activated");
    }

    public void resetPassword(String token, String password) {
        setPassword(token, TokenPurpose.RESET, password, "Password reset");
    }

    /** Never says whether the account exists. Someone who lost their invitation gets a new one. */
    public void forgotPassword(String email) {
        accounts.findByEmail(normalise(email)).ifPresent(a -> {
            String name = a.actor().name();
            if (a.status() == AccountStatus.ACTIVE) {
                accountEmails.sendPasswordReset(a.kind(), a.id(), name, a.email());
                audit.recordAs(a.actor(), a.hospitalId(), "Password reset sent", "User", a.id(), List.of());
            } else if (a.status() == AccountStatus.INVITED) {
                accountEmails.sendInvite(a.kind(), a.id(), name, a.email(), "Your T-Medical invitation");
                audit.recordAs(a.actor(), a.hospitalId(), "Invite resent", "User", a.id(), List.of());
            }
        });
    }

    private void setPassword(String token, TokenPurpose purpose, String password, String action) {
        if (tooLong(password)) throw new BadRequestException("Use a shorter password (72 characters at most).");
        AccountToken link = tokens.findByTokenHashAndPurpose(Tokens.hash(token), purpose)
                .orElseThrow(() -> new BadRequestException(LINK_DEAD));
        UserKind kind = link.getUserKind();
        String userId = link.getUserId();
        if (tokens.use(link.getId(), clock.instant()) == 0) throw new BadRequestException(LINK_DEAD);

        AccountProvider provider = accounts.of(kind);
        Account account = provider.findById(userId)
                .filter(a -> a.status() != AccountStatus.DISABLED)
                .orElseThrow(() -> new BadRequestException(LINK_DEAD));
        provider.setPassword(userId, passwords.encode(password));
        // Anyone still signed in with the old password is signed out
        sessions.endAll(kind, userId);
        audit.recordAs(account.actor(), account.hospitalId(), action, "User", userId, List.of());
    }

    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
