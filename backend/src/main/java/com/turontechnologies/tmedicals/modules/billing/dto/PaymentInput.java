package com.turontechnologies.tmedicals.modules.billing.dto;

import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An offline payment: Cash, Bank transfer or POS. */
public record PaymentInput(
        @NotNull(message = "Enter the amount received.") Long amount,
        @NotNull(message = "Choose how the patient paid.") PaymentMethod method,
        @Size(max = 100, message = "Use a shorter reference.") String reference) {}
