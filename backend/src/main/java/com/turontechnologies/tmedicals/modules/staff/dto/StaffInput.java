package com.turontechnologies.tmedicals.modules.staff.dto;

import com.turontechnologies.tmedicals.modules.patients.dto.PhotoLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** The add-staff dialog (contract §11.3). {@code departments} come from the role. */
public record StaffInput(
        @NotBlank(message = "Enter the staff member’s name.") @Size(max = 120, message = "Use a shorter name.") String name,
        @NotBlank(message = "Enter a job title.") @Size(max = 80, message = "Use a shorter job title.") String title,
        @NotBlank(message = "Check the email address.") @Email(message = "Check the email address.")
                @Size(max = 200, message = "Check the email address.") String email,
        @NotBlank(message = "Enter a phone number.") @Size(max = 30, message = "Enter a phone number.") String phone,
        @NotNull(message = "Choose sex.") @Pattern(regexp = "Female|Male", message = "Choose sex.") String sex,
        @Past(message = "Enter a date of birth in the past.") LocalDate dob,
        @NotNull(message = "Enter the employment date.") LocalDate employedAt,
        @Size(max = 60, message = "Use a shorter licence number.") String licence,
        @Size(max = 400, message = "Use a shorter address.") String address,
        @PhotoLimit String photo,
        @NotBlank(message = "Choose a role.") String roleId,
        @Valid StaffNokInput nok) {}
