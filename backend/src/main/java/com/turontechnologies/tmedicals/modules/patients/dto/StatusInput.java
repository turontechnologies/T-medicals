package com.turontechnologies.tmedicals.modules.patients.dto;

import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code reason} is required when suspending. */
public record StatusInput(@NotNull(message = "Choose Active or Suspended.") PatientStatus status,
        @Size(max = 400) String reason) {}
