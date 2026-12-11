package com.turontechnologies.tmedicals.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Base class for expected, client-facing errors. Throw a subclass from services. */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
