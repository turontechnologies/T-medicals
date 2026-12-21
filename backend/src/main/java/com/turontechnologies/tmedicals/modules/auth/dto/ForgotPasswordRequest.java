package com.turontechnologies.tmedicals.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequest(@NotBlank(message = "Enter a valid email address.") String email) {}
