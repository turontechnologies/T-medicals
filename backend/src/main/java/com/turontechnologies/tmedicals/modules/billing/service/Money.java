package com.turontechnologies.tmedicals.modules.billing.service;

import java.util.Locale;

/** Amounts in user-facing messages, e.g. "₦5,000". */
public final class Money {

    private Money() {}

    public static String naira(long amount) {
        return "₦" + String.format(Locale.US, "%,d", amount);
    }
}
