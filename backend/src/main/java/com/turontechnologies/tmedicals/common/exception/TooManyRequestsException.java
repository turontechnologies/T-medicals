package com.turontechnologies.tmedicals.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 429 with a {@code Retry-After} header, in seconds. */
@Getter
public class TooManyRequestsException extends ApiException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
