package com.turontechnologies.tmedicals.modules.consultations.dto;

import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;

/** The completed consultation and the prescription it raised, if any. {@code labTask} joins with the lab module. */
public record Completed(ConsultationResponse consultation, PharmacyTaskResponse pharmacyTask) {}
