package com.turontechnologies.tmedicals.modules.pharmacy.dto;

/** Tab counts and the sidebar badge ({@code ready}). */
public record PharmacyCounts(long open, long pending, long ready, long awaitingDoctor, long completedToday) {}
