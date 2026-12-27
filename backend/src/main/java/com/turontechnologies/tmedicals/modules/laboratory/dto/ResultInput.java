package com.turontechnologies.tmedicals.modules.laboratory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * A result for one test (contract §8.5). {@code file} is a new upload ({@code name} and
 * {@code dataUrl}), the current file to keep ({@code id}), or null for none.
 */
public record ResultInput(
        @Size(max = 500, message = "Keep the result under 500 characters.") String value,
        String flag,
        @Size(max = 2000, message = "Keep the comment under 2,000 characters.") String comment,
        @Valid FileInput file,
        @Size(max = 500) String reason) {

    public record FileInput(
            String id,
            @Size(max = 200, message = "Use a shorter file name.") String name,
            String dataUrl) {}
}
