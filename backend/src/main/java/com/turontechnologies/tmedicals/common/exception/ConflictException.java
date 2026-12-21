package com.turontechnologies.tmedicals.common.exception;

import org.springframework.http.HttpStatus;

/** A business rule or the current state doesn't allow this. The message is shown to the user as is. */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
