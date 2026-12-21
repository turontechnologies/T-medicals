package com.turontechnologies.tmedicals.modules.billing.dto;

/** The bill after a payment or refund, the transaction written, and its receipt. */
public record PaymentResult(BillResponse bill, TransactionResponse transaction, Receipt receipt) {}
