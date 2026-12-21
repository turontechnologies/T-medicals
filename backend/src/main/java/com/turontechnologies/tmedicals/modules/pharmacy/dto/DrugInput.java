package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Add or edit a drug. {@code qty} is used only when adding; later stock goes through restock. */
public record DrugInput(
        @NotBlank(message = "Enter the drug name.") @Size(max = 120) String name,
        @NotBlank(message = "Choose a category.") @Size(max = 60) String category,
        @NotBlank(message = "Enter the unit, such as tablet or bottle.") @Size(max = 30) String unit,
        @NotNull(message = "Enter a price of at least 1.") @Min(value = 1, message = "Enter a price of at least 1.") Long price,
        @Min(value = 0, message = "Stock can’t be negative.") Integer qty,
        @NotNull(message = "Reorder level can’t be negative.") @Min(value = 0, message = "Reorder level can’t be negative.") Integer reorder,
        @NotNull(message = "Enter the expiry date.") LocalDate expiry) {}
