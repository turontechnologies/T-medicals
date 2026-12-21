package com.turontechnologies.tmedicals.modules.patients.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** An image data URL of at most 2 MB once decoded. */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PhotoLimit.Check.class)
public @interface PhotoLimit {

    long MAX_BYTES = 2L * 1024 * 1024;

    String message() default "Use a photo under 2 MB.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Check implements ConstraintValidator<PhotoLimit, String> {
        @Override
        public boolean isValid(String value, ConstraintValidatorContext ctx) {
            if (value == null || value.isEmpty()) return true;
            if (!value.startsWith("data:image/")) {
                ctx.disableDefaultConstraintViolation();
                ctx.buildConstraintViolationWithTemplate("Use a JPG or PNG photo.").addConstraintViolation();
                return false;
            }
            int comma = value.indexOf(',');
            long base64 = comma < 0 ? value.length() : value.length() - comma - 1;
            return base64 * 3 / 4 <= MAX_BYTES;
        }
    }
}
