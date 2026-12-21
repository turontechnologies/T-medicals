package com.turontechnologies.tmedicals.security;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.util.Map;

/**
 * The signed-in person. Loaded from the database on every request, so disabling an account,
 * suspending a hospital or changing a role takes effect at once.
 *
 * @param hospitalId null for platform admins
 * @param perms      level by module or area label, e.g. {@code {"patients": 2}}
 * @param fullAccess the hospital's locked Global Admin role, which always sees everything
 */
public record AuthenticatedUser(
        String id,
        UserKind kind,
        String hospitalId,
        String name,
        String role,
        Map<String, Integer> perms,
        String sessionId,
        boolean fullAccess) {

    public int level(String key) {
        return perms.getOrDefault(key, 0);
    }

    public ActorRef toActor() {
        return new ActorRef(id, name, role);
    }
}
