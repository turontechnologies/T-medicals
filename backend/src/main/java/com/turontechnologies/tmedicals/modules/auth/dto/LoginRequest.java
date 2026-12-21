package com.turontechnologies.tmedicals.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Enter a valid email address.") String email,
        @NotBlank(message = "Enter your password.") String password) {

    /** Leaves out the password. */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
