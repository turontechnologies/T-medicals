package com.turontechnologies.tmedicals.modules.patients.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HmoInput(
        @NotBlank(message = "Enter the HMO's name.") @Size(max = 120) String provider,
        @NotBlank(message = "Enter the HMO number.") @Size(max = 60) String number) {}
