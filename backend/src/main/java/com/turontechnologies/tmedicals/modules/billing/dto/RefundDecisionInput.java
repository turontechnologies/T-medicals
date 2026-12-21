package com.turontechnologies.tmedicals.modules.billing.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code note} is required when rejecting. */
public record RefundDecisionInput(
        @NotNull(message = "Choose approve or reject.") Boolean approve, @Size(max = 400) String note) {}
