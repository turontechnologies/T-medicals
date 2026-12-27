package com.turontechnologies.tmedicals.modules.staff.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StaffNokInput(
        @NotBlank(message = "Enter the next of kin’s name.") @Size(max = 120, message = "Use a shorter name.") String name,
        @Size(max = 60, message = "Use a shorter relationship.") String relationship,
        @NotBlank(message = "Enter the next of kin’s phone number.") @Size(max = 30, message = "Enter a phone number.")
                String phone,
        @Email(message = "Check the email address.") @Size(max = 200, message = "Check the email address.") String email,
        @Size(max = 300, message = "Use a shorter address.") String address) {}
