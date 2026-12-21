package com.turontechnologies.tmedicals.modules.patients.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** The register-patient dialog (contract §5.2). Lists may be left out. */
public record PatientInput(
        @NotBlank(message = "Enter the patient’s name.") @Size(max = 120, message = "Use a shorter name.") String name,
        @NotNull(message = "Choose sex.") @Pattern(regexp = "Female|Male", message = "Choose sex.") String sex,
        @NotNull(message = "Enter a date of birth in the past.") @Past(message = "Enter a date of birth in the past.")
                LocalDate dob,
        @NotBlank(message = "Enter a phone number.") @Size(max = 30, message = "Enter a phone number.") String phone,
        @Email(message = "Check the email address.") @Size(max = 254, message = "Check the email address.")
                String email,
        @Size(max = 300, message = "Use a shorter address.") String address,
        @PhotoLimit String photo,
        @Size(max = 5) String blood,
        @Size(max = 5) String genotype,
        List<@NotBlank @Size(max = 120) String> allergies,
        List<@NotBlank @Size(max = 120) String> conditions,
        List<@NotBlank @Size(max = 120) String> medications,
        @Valid HmoInput hmo,
        @Valid NokInput nok) {}
