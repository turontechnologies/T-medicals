package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RestockInput(
        @NotNull(message = "Enter a quantity of at least 1.") @Min(value = 1, message = "Enter a quantity of at least 1.")
        @Max(value = 1_000_000, message = "That quantity is too large.") Integer qty,
        @NotNull(message = "Enter the expiry date.") LocalDate expiry,
        @Size(max = 60) String batch) {}
