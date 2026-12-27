package com.turontechnologies.tmedicals.modules.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new Super Admin (§16.7). They are invited by email and set their own password. */
public record PlatformUserInput(
        @NotBlank(message = "Enter their name.") @Size(max = 120) String name,
        @NotBlank(message = "Enter their email address.")
                @Pattern(regexp = "\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*", message = "Check the highlighted email address.")
                @Size(max = 200) String email,
        @Size(max = 40) String phone,
        @NotBlank(message = "Choose a role.") String roleId) {}
