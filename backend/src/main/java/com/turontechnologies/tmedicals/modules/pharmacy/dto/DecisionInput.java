package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.NotNull;

public record DecisionInput(@NotNull(message = "Approve or reject the request.") Boolean approve) {}
