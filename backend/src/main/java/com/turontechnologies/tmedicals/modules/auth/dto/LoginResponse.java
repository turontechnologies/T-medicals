package com.turontechnologies.tmedicals.modules.auth.dto;

public record LoginResponse(String accessToken, String refreshToken, Object me) {}
