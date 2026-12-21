package com.turontechnologies.tmedicals.modules.billing.paystack;

/** The two Paystack calls the server makes. Amounts here are in kobo (₦1 = 100). */
public interface PaystackClient {

    /** Starts a checkout and returns the access code for Paystack's inline popup. */
    String initialize(String reference, long amountKobo, String email, String currency);

    /** Asks Paystack what happened to a checkout. Never trust the browser's word for it. */
    Verification verify(String reference);

    /**
     * @param status Paystack's status: success, failed, abandoned, reversed, or one of the
     *               still-waiting states (ongoing, pending, processing, queued)
     */
    record Verification(boolean found, String status, long amountKobo, String currency) {

        public static Verification notFound() {
            return new Verification(false, "", 0, "");
        }

        public boolean successful() {
            return found && "success".equals(status);
        }

        public boolean failed() {
            return found && ("failed".equals(status) || "abandoned".equals(status) || "reversed".equals(status));
        }
    }
}
