package com.turontechnologies.tmedicals.modules.billing.dto;

/** What the client needs to open Paystack's inline popup. {@code amount} is in naira. */
public record OnlineInitResponse(
        String reference, String accessCode, String publicKey, long amount, String email, String label,
        String merchant) {}
