package com.turontechnologies.tmedicals.modules.auth.account;

import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.util.Optional;

/** Implemented by each module that owns people who can sign in (staff and platform). */
public interface AccountProvider {

    UserKind kind();

    /** @param email lower case */
    Optional<Account> findByEmail(String email);

    Optional<Account> findById(String id);

    /** The {@code Me} response body. */
    Object describe(String id);

    AuthenticatedUser principal(String id, String sessionId);

    void signedIn(String id, Instant at);

    /** Also turns an Invited account Active. */
    void setPassword(String id, String hash);
}
