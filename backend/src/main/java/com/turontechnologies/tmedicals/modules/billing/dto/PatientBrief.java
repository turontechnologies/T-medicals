package com.turontechnologies.tmedicals.modules.billing.dto;

/** The patient named on a bill or transaction row. */
public record PatientBrief(String id, String name, String photo) {}
