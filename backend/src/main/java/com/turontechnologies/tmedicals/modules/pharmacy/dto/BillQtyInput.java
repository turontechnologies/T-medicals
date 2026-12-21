package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BillQtyInput(
        @NotNull(message = "Enter how many to bill.") @Min(value = 0, message = "Enter how many to bill.") Integer billQty,
        @Size(max = 400) String reason) {}
