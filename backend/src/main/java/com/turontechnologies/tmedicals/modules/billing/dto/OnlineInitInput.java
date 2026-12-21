package com.turontechnologies.tmedicals.modules.billing.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** {@code email} is optional: the patient's email on file is used when it is left out. */
public record OnlineInitInput(
        @NotBlank(message = "Choose a bill.") String billId,
        @NotNull(message = "Enter the amount to pay.") Long amount,
        @Email(message = "Check the email address.") String email) {}
