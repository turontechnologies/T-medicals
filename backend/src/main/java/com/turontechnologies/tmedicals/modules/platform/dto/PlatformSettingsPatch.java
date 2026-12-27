package com.turontechnologies.tmedicals.modules.platform.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Edits the platform details (§16.6). Fields left out stay as they are; text is trimmed, and only the name can't be
 * left empty. {@code commission} is accepted only so that it can be refused: it has its own endpoint.
 */
public record PlatformSettingsPatch(
        @Pattern(regexp = FILLED, message = "Enter the platform name.") @Size(max = 120) String name,
        @Size(max = 200) String legalName,
        @Size(max = 40) String rcNumber,
        @Pattern(regexp = EMAIL_OR_EMPTY, message = "Check the support email address.") @Size(max = 200)
                String supportEmail,
        @Size(max = 40) String supportPhone,
        @Size(max = 200) String website,
        @Size(max = 400) String address,
        @Pattern(regexp = "NGN|GHS|KES|USD", message = "Choose NGN, GHS, KES or USD.") String currency,
        @Pattern(regexp = "Africa/Lagos|Africa/Accra|Africa/Nairobi",
                message = "Choose Africa/Lagos, Africa/Accra or Africa/Nairobi.") String timezone,
        @PositiveOrZero(message = "The default registration fee can’t be negative.") Long defaultRegFee,
        @PositiveOrZero(message = "The default consultation fee can’t be negative.") Long defaultGeneral,
        Object commission) {

    private static final String FILLED = "[\\s\\S]*\\S[\\s\\S]*";
    private static final String EMAIL_OR_EMPTY = "\\s*|\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*";
}
