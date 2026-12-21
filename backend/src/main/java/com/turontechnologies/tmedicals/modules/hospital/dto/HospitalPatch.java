package com.turontechnologies.tmedicals.modules.hospital.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Edits a hospital's details. Fields left out stay as they are; an empty website or logo clears it.
 * {@code code} is accepted only so that an attempt to change it can be refused.
 */
public record HospitalPatch(
        String code,
        @Pattern(regexp = FILLED, message = "Enter the hospital’s name.") @Size(max = 200) String name,
        @Pattern(regexp = FILLED, message = "Choose the type of hospital.") @Size(max = 60) String type,
        @Pattern(regexp = FILLED, message = "Enter the registration number.") @Size(max = 80) String reg,
        @PositiveOrZero(message = "Beds can’t be negative.") Integer beds,
        @Pattern(regexp = HospitalInput.EMAIL, message = "Check the highlighted email address.") @Size(max = 200)
                String email,
        @Pattern(regexp = FILLED, message = "Enter the hospital’s phone number.") @Size(max = 40) String phone,
        @Size(max = 200) String website,
        @Pattern(regexp = FILLED, message = "Enter the street address.") @Size(max = 400) String address,
        @Pattern(regexp = FILLED, message = "Enter the city.") @Size(max = 80) String city,
        @Pattern(regexp = FILLED, message = "Enter the state.") @Size(max = 80) String state,
        @Pattern(regexp = HospitalInput.CURRENCY, message = "Use a three-letter currency code.") String currency,
        @Size(max = HospitalInput.LOGO_MAX, message = "Use a logo under 2 MB.")
                @Pattern(regexp = HospitalInput.LOGO, message = "Use an image for the logo.")
                String logo) {

    /** Has at least one character that isn't a space. */
    private static final String FILLED = "[\\s\\S]*\\S[\\s\\S]*";
}
