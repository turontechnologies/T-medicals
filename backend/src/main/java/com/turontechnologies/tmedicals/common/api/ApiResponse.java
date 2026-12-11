package com.turontechnologies.tmedicals.common.api;

import java.time.Instant;

/**
 * Standard envelope for every API response.
 * Mirrored on the frontend by {@code ApiResponse<T>} in src/types/api.ts.
 */
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, null, data, Instant.now());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data, Instant.now());
    }

    public static <T> ApiResponse<T> error(String message, T details) {
        return new ApiResponse<>(false, message, details, Instant.now());
    }
}
