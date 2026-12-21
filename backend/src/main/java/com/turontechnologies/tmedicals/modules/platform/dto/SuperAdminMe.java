package com.turontechnologies.tmedicals.modules.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.PlatformArea;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.util.Map;

/** {@code Me} for a platform admin (frontend: types/domain.ts), plus the role's permissions. */
public record SuperAdminMe(
        UserKind kind,
        String id,
        String name,
        String email,
        String phone,
        String roleId,
        String role,
        Map<PlatformArea, Integer> perms,
        AccountStatus status,
        @JsonInclude(JsonInclude.Include.ALWAYS) Instant lastSignIn,
        Instant createdAt,
        String photo) {

    public static SuperAdminMe from(SuperAdmin a) {
        return new SuperAdminMe(
                UserKind.SUPER, a.getId(), a.getName(), a.getEmail(), a.getPhone(), a.getRole().getId(),
                a.getRole().getName(), Map.copyOf(a.getRole().getPerms()), a.getStatus(), a.getLastSignIn(),
                a.getCreatedAt(), a.getPhoto());
    }
}
