package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionScope;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformSettingsRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T-Medical's commission on one hospital transaction ({@code platformFee} in core.ts). It is worked
 * out when the transaction is written and stored with it, so changing the commission never rewrites
 * the past.
 */
@Service
@RequiredArgsConstructor
public class CommissionService {

    private final PlatformSettingsRepository settings;

    /** The commission on a payment, and how it was worked out, so a later refund can follow it. */
    public record Charge(long fee, CommissionType type) {}

    @Transactional(readOnly = true)
    public Charge payment(long amount, PaymentMethod method) {
        PlatformSettings s = settings.findById(PlatformSettings.ID).orElseGet(PlatformSettings::defaults);
        return new Charge(fee(s, amount, TransactionType.PAYMENT, method), s.getCommissionType());
    }

    /**
     * The commission a refund hands back, as a positive amount. It is the same share of the commission still held
     * on the bill's percentage-charged payments as the refund is of the money still paid on the bill. Today's
     * settings play no part: a rate change, or a switch between percentage and flat fee, doesn't change what an
     * earlier payment hands back. A flat fee is per payment, so it is never handed back.
     *
     * @param netPaid what the bill holds before this refund: payments minus earlier refunds
     * @param percentHeld commission on the bill's percentage-charged payments, minus what earlier refunds handed back
     */
    static long refund(long amount, long netPaid, long percentHeld) {
        if (amount <= 0 || netPaid <= 0 || percentHeld <= 0) return 0;
        long f = BigDecimal.valueOf(percentHeld)
                .multiply(BigDecimal.valueOf(Math.min(amount, netPaid)))
                .divide(BigDecimal.valueOf(netPaid), 0, RoundingMode.HALF_UP)
                .longValueExact();
        return Math.min(f, percentHeld);
    }

    /** {@link #refund} as the negative fee stored on the refund. */
    public long refundFee(long amount, long netPaid, long percentHeld) {
        return -refund(amount, netPaid, percentHeld);
    }

    static long fee(PlatformSettings s, long amount, TransactionType type, PaymentMethod method) {
        if (s.getCommissionAppliesTo() == CommissionScope.ONLINE_ONLY && method != PaymentMethod.ONLINE) return 0;
        if (s.getCommissionType() == CommissionType.FIXED) {
            return type == TransactionType.PAYMENT ? Math.min(amount, s.getCommissionFixed()) : 0;
        }
        long f = BigDecimal.valueOf(amount)
                .multiply(s.getCommissionRate())
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
        if (s.getCommissionCap() > 0) f = Math.min(f, s.getCommissionCap());
        return type == TransactionType.REFUND ? -f : f;
    }

    /** "1.5% of each payment, up to ₦2,000" or "₦500 per payment", as {@code commissionText} in admin.tsx. */
    @Transactional(readOnly = true)
    public String text() {
        PlatformSettings s = settings.findById(PlatformSettings.ID).orElseGet(PlatformSettings::defaults);
        if (s.getCommissionType() == CommissionType.FIXED) {
            return com.turontechnologies.tmedicals.modules.billing.service.Money.naira(s.getCommissionFixed()) + " per payment";
        }
        String rate = s.getCommissionRate().stripTrailingZeros().toPlainString();
        return rate + "% of each payment" + (s.getCommissionCap() > 0
                ? ", up to " + com.turontechnologies.tmedicals.modules.billing.service.Money.naira(s.getCommissionCap())
                : "");
    }

    /** The sentence at the top of platform finance, as {@code commissionLong} in admin.tsx. */
    @Transactional(readOnly = true)
    public String longText() {
        PlatformSettings s = settings.findById(PlatformSettings.ID).orElseGet(PlatformSettings::defaults);
        String on = s.getCommissionAppliesTo() == CommissionScope.ONLINE_ONLY ? "every online payment" : "every payment";
        if (s.getCommissionType() == CommissionType.FIXED) {
            return "T-Medical earns a flat "
                    + com.turontechnologies.tmedicals.modules.billing.service.Money.naira(s.getCommissionFixed())
                    + " on " + on + " hospitals receive.";
        }
        String rate = s.getCommissionRate().stripTrailingZeros().toPlainString();
        return "T-Medical earns " + rate + "% of " + on + " hospitals receive" + (s.getCommissionCap() > 0
                ? ", capped at " + com.turontechnologies.tmedicals.modules.billing.service.Money.naira(s.getCommissionCap())
                        + " per payment"
                : "") + ".";
    }
}
