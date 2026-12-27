package com.turontechnologies.tmedicals.modules.platform.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Edits a Super Admin (§16.7). Fields left out stay as they are. {@code email} is accepted only so that a change can
 * be refused: it is what they sign in with.
 */
public record PlatformUserPatch(
        @Pattern(regexp = "[\\s\\S]*\\S[\\s\\S]*", message = "Enter their name.") @Size(max = 120) String name,
        @Size(max = 40) String phone,
        String roleId,
        String email) {}
