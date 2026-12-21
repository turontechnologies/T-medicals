package com.turontechnologies.tmedicals.modules.hospital.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record HospitalAdminInput(
        @NotBlank(message = "Enter the admin’s name.") @Size(max = 120) String name,
        @NotBlank(message = "Enter the admin’s email.")
                @Size(max = 200)
                @Pattern(regexp = HospitalInput.EMAIL, message = "Check the highlighted email address.")
                String email,
        @Size(max = 40) String phone,
        @Size(max = 80) String title) {}
