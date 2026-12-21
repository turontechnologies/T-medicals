package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/** Quantities to hand over now, keyed by item index ("0", "1", …). */
public record DispenseInput(@NotNull(message = "Enter a quantity to dispense.") Map<String, Integer> quantities) {}
