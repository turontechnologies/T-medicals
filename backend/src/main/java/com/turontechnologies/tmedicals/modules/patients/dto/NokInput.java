package com.turontechnologies.tmedicals.modules.patients.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NokInput(
        @NotBlank(message = "Enter the next of kin's name.") @Size(max = 120) String name,
        @Size(max = 60) String relationship,
        @NotBlank(message = "Enter the next of kin's phone number.") @Size(max = 30) String phone,
        @Email(message = "Check the email address.") @Size(max = 254) String email,
        @Size(max = 300) String address) {}
