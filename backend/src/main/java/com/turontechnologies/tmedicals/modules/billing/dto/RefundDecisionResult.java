package com.turontechnologies.tmedicals.modules.billing.dto;

/** {@code transaction} is left out when the refund was rejected. */
public record RefundDecisionResult(BillResponse bill, TransactionResponse transaction) {}
