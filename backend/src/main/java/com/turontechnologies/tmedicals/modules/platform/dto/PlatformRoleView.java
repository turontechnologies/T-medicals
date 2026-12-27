package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.LinkedHashMap;
import java.util.Map;

/** {@code PlatformRole} in the contract (§16.8). {@code perms} lists every area; {@code userCount} is left out after a save. */
public record PlatformRoleView(String id, String name, String description, boolean locked, Map<String, Integer> perms,
        Long userCount) {

    public static PlatformRoleView of(PlatformRole r, Long userCount) {
        Map<String, Integer> perms = new LinkedHashMap<>();
        for (PlatformArea a : PlatformArea.values()) perms.put(a.label(), r.level(a));
        return new PlatformRoleView(r.getId(), r.getName(), r.getDescription() == null ? "" : r.getDescription(),
                r.isLocked(), perms, userCount);
    }
}
