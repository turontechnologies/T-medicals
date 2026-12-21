package com.turontechnologies.tmedicals.modules.billing.dto;

import jakarta.validation.constraints.NotBlank;

public record ReferenceInput(@NotBlank(message = "Send the payment reference.") String reference) {}
