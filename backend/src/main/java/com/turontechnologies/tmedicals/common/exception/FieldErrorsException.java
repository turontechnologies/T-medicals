package com.turontechnologies.tmedicals.common.exception;

import java.util.Map;
import lombok.Getter;

/** A 400 with one message per field, for checks that bean validation can't express. */
@Getter
public class FieldErrorsException extends RuntimeException {

    private final transient Map<String, String> errors;

    public FieldErrorsException(Map<String, String> errors) {
        super("Check the highlighted fields.");
        this.errors = Map.copyOf(errors);
    }

    public static FieldErrorsException of(String field, String message) {
        return new FieldErrorsException(Map.of(field, message));
    }
}
