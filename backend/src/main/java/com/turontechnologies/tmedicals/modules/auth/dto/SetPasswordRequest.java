package com.turontechnologies.tmedicals.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Accepts an invitation or finishes a password reset. */
public record SetPasswordRequest(
        @NotBlank(message = "This link is incomplete.") String token,
        @NotBlank(message = "Enter a password.") @Size(min = 8, message = "Use at least 8 characters.")
                String password) {

    /** Leaves out the token and password. */
    @Override
    public String toString() {
        return "SetPasswordRequest[]";
    }
}
