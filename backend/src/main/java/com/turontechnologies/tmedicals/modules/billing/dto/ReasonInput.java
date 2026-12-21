package com.turontechnologies.tmedicals.modules.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReasonInput(@NotBlank(message = "Give a reason.") @Size(max = 400) String reason) {}
