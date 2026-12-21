package com.turontechnologies.tmedicals.modules.auth.account;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.security.UserKind;

/**
 * What sign-in needs to know about someone, whichever kind of user they are.
 *
 * @param hospitalId      null for platform admins
 * @param workspaceActive false when their hospital isn't Active
 */
public record Account(
        UserKind kind,
        String id,
        String email,
        String hospitalId,
        AccountStatus status,
        String passwordHash,
        boolean workspaceActive,
        ActorRef actor) {

    public boolean canSignIn() {
        return status == AccountStatus.ACTIVE && workspaceActive;
    }

    /** Leaves out the password hash. */
    @Override
    public String toString() {
        return "Account[" + kind + " " + id + "]";
    }
}
