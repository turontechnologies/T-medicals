package com.turontechnologies.tmedicals.modules.consultations.dto;

/** The completed consultation. {@code pharmacyTask} and {@code labTask} join when those modules exist. */
public record Completed(ConsultationResponse consultation) {}
