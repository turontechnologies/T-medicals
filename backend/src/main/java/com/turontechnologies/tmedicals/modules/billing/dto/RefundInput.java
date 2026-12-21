package com.turontechnologies.tmedicals.modules.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RefundInput(
        @NotNull(message = "Enter an amount of at least ₦1.") @Positive(message = "Enter an amount of at least ₦1.")
                Long amount,
        @NotBlank(message = "Give a reason.") @Size(max = 400) String reason) {}
