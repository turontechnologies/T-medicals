package com.turontechnologies.tmedicals.security;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.UnauthorizedException;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Reads the signed-in person and checks their permissions. Services call this, never the request. */
@Component
public class CurrentUser {

    public Optional<AuthenticatedUser> find() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuthenticatedUser user
                ? Optional.of(user)
                : Optional.empty();
    }

    public AuthenticatedUser get() {
        return find().orElseThrow(() -> new UnauthorizedException("Sign in to continue."));
    }

    public ActorRef actor() {
        return find().map(AuthenticatedUser::toActor).orElse(ActorRef.SYSTEM);
    }

    /** The caller's hospital. This is the only source of a hospital id for hospital endpoints. */
    public String hospitalId() {
        AuthenticatedUser user = get();
        if (user.kind() != UserKind.STAFF) throw new ForbiddenException("Only hospital staff can do this.");
        return user.hospitalId();
    }

    /** @param what completes "Your role can’t ...", e.g. "record payments" */
    public void require(Module module, int level, String what) {
        AuthenticatedUser user = get();
        if (user.kind() != UserKind.STAFF || user.level(module.label()) < level) {
            throw new ForbiddenException("Your role can’t %s. Ask your hospital admin for access.".formatted(what));
        }
    }

    /** @param what completes "Your role can’t ...", e.g. "activate hospitals" */
    public void requirePlatform(PlatformArea area, int level, String what) {
        AuthenticatedUser user = get();
        if (user.kind() != UserKind.SUPER) throw new ForbiddenException("Only T-Medical admins can do this.");
        if (user.level(area.label()) < level) {
            throw new ForbiddenException("Your role can’t %s. Ask a Super Admin for access.".formatted(what));
        }
    }
}
