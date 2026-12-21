package com.turontechnologies.tmedicals.modules.billing.paystack;

import com.turontechnologies.tmedicals.common.exception.ApiException;
import org.springframework.http.HttpStatus;

/** Paystack couldn't be reached or answered with an error. Nothing was recorded. */
public class PaystackUnavailableException extends ApiException {

    public PaystackUnavailableException() {
        super(HttpStatus.BAD_GATEWAY, "We couldn’t reach Paystack. Try again in a moment.");
    }
}
