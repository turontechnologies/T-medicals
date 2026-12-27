package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import java.time.Instant;

/** {@code SuperAdmin} in the contract (§16.7). {@code lastSignIn} is left out until they first sign in. */
public record PlatformUserResponse(String id, String name, String email, String phone, Role role, AccountStatus status,
        Instant lastSignIn, Instant createdAt) {

    public record Role(String id, String name, boolean locked) {}

    public static PlatformUserResponse of(SuperAdmin a) {
        return new PlatformUserResponse(a.getId(), a.getName(), a.getEmail(), a.getPhone(),
                new Role(a.getRole().getId(), a.getRole().getName(), a.getRole().isLocked()), a.getStatus(),
                a.getLastSignIn(), a.getCreatedAt());
    }
}
