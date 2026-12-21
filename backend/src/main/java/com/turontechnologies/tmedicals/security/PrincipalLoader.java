package com.turontechnologies.tmedicals.security;

import com.turontechnologies.tmedicals.security.jwt.JwtService.AccessClaims;
import java.util.Optional;

/** Turns a valid access token into the current user, or empty if they may no longer sign in. */
public interface PrincipalLoader {

    Optional<AuthenticatedUser> load(AccessClaims claims);
}
