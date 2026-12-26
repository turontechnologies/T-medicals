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

    @Transactional(readOnly = true)
    public long platformFee(long amount, TransactionType type, PaymentMethod method) {
        PlatformSettings s = settings.findById(PlatformSettings.ID).orElseGet(PlatformSettings::defaults);
        return fee(s, amount, type, method);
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
}
