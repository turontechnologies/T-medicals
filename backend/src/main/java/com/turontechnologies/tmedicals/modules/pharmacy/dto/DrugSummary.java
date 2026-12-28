package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import java.util.List;

/** The inventory header chips and category filter (contract §7.10). {@code stockValue} is in naira. */
public record DrugSummary(
        long total, long lowStock, long outOfStock, long expiringSoon, long expired, long stockValue,
        List<String> categories) {}
