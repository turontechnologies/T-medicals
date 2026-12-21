package com.turontechnologies.tmedicals.modules.hospital.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Onboards a hospital. Lengths match the columns in V1. */
public record HospitalInput(
        @NotBlank(message = "Enter the hospital’s name.") @Size(max = 200) String name,
        @NotBlank(message = "Enter a short code.")
                @Pattern(regexp = "\\s*[A-Za-z]{2,4}\\s*", message = "Use 2 to 4 letters for the short code.")
                String code,
        @NotBlank(message = "Choose the type of hospital.") @Size(max = 60) String type,
        @NotBlank(message = "Enter the registration number.") @Size(max = 80) String reg,
        @PositiveOrZero(message = "Beds can’t be negative.") Integer beds,
        @NotBlank(message = "Enter the hospital’s email.")
                @Size(max = 200)
                @Pattern(regexp = EMAIL, message = "Check the highlighted email address.")
                String email,
        @NotBlank(message = "Enter the hospital’s phone number.") @Size(max = 40) String phone,
        @Size(max = 200) String website,
        @NotBlank(message = "Enter the street address.") @Size(max = 400) String address,
        @NotBlank(message = "Enter the city.") @Size(max = 80) String city,
        @NotBlank(message = "Enter the state.") @Size(max = 80) String state,
        @Pattern(regexp = CURRENCY, message = "Use a three-letter currency code.") String currency,
        @Size(max = LOGO_MAX, message = "Use a logo under 2 MB.")
                @Pattern(regexp = LOGO, message = "Use an image for the logo.")
                String logo,
        @NotEmpty(message = "Add at least one hospital admin.") List<@Valid @NotNull HospitalAdminInput> admins) {

    static final String EMAIL = "\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*";
    static final String CURRENCY = "[A-Z]{3}";
    /** Empty clears it. Only https and inline images, so a logo can never carry a script URL. */
    static final String LOGO = "|(https://|data:image/)[\\s\\S]*";
    /** 2 MB once base64-encoded. */
    static final int LOGO_MAX = 2_900_000;
}
