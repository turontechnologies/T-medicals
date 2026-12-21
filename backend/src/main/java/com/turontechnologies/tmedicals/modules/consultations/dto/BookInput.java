package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code doctorId} null or left out means "any doctor". */
public record BookInput(
        @NotBlank(message = "Choose a patient.") String patientId,
        @NotBlank(message = "Choose an active consultation type.") String typeId,
        String doctorId) {}
