package com.turontechnologies.tmedicals.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record RefreshRequest(@NotBlank(message = "A refresh token is required.") String refreshToken) {}
