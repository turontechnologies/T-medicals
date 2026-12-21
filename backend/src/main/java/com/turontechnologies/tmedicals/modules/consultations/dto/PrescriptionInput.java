package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.constraints.Size;

public record PrescriptionInput(
        String drugId, Integer qty, @Size(max = 120) String dose, @Size(max = 120) String freq,
        @Size(max = 120) String duration) {}
