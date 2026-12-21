package com.turontechnologies.tmedicals.modules.hospital.dto;

import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import jakarta.validation.constraints.NotNull;

public record HospitalStatusInput(@NotNull(message = "Choose a status.") HospitalStatus status) {}
