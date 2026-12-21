package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.Size;

public record SubstitutionInput(@Size(max = 20) String drugId, @Size(max = 400) String reason) {}
