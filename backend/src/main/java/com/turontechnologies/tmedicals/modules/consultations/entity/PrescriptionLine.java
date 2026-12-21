package com.turontechnologies.tmedicals.modules.consultations.entity;

/** One drug the doctor means to prescribe ({@code PrescriptionInput} in domain.ts). */
public record PrescriptionLine(String drugId, int qty, String dose, String freq, String duration) {}
