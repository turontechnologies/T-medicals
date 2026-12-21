package com.turontechnologies.tmedicals.modules.pharmacy.service;

/** One drug a doctor prescribes when completing a consultation. Checked before it gets here. */
public record PrescriptionRequest(String drugId, int qty, String dose, String freq, String duration) {}
