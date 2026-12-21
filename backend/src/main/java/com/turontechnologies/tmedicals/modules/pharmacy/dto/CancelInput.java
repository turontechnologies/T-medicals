package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.Size;

public record CancelInput(@Size(max = 400) String reason) {}
