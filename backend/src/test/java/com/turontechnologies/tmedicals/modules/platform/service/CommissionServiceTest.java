package com.turontechnologies.tmedicals.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionScope;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The commission rules on payments and refunds. 2.5% capped at ₦5,000 unless a test says otherwise. */
class CommissionServiceTest {

    private static PlatformSettings settings(CommissionScope scope) {
        PlatformSettings s = PlatformSettings.defaults();
        ReflectionTestUtils.setField(s, "commissionAppliesTo", scope);
        return s;
    }

    @Test
    void onAllPaymentsARefundReturnsItsShareOfTheCommission() {
        PlatformSettings all = settings(CommissionScope.ALL);
        assertThat(CommissionService.fee(all, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(125);
        // 2.5% of ₦500 is ₦12.50, rounded half up.
        assertThat(CommissionService.refund(all, 500, 5000, 0, 125)).isEqualTo(13);
    }

    @Test
    void onOnlinePaymentsOnlyARefundReturnsCommissionOnTheOnlineShare() {
        PlatformSettings online = settings(CommissionScope.ONLINE_ONLY);
        assertThat(CommissionService.fee(online, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isZero();
        assertThat(CommissionService.fee(online, 5000, TransactionType.PAYMENT, PaymentMethod.ONLINE)).isEqualTo(125);

        // Paid online: the refund hands back commission (it used to hand back nothing).
        assertThat(CommissionService.refund(online, 500, 5000, 5000, 125)).isEqualTo(13);
        // ₦2,000 cash and ₦3,000 online, ₦75 commission: 60% of a ₦1,000 refund is ₦600, and 2.5% of that is ₦15.
        assertThat(CommissionService.refund(online, 1000, 5000, 3000, 75)).isEqualTo(15);
        // Paid in cash: no commission was taken, so none comes back.
        assertThat(CommissionService.refund(online, 1000, 5000, 0, 0)).isZero();
    }

    @Test
    void aRefundNeverReturnsMoreThanTheBillStillHolds() {
        PlatformSettings raised = settings(CommissionScope.ALL);
        ReflectionTestUtils.setField(raised, "commissionRate", new BigDecimal("10.00"));
        // Paid at 2.5% (₦125 kept); the rate is now 10%, but only ₦125 can come back.
        assertThat(CommissionService.refund(raised, 5000, 5000, 0, 125)).isEqualTo(125);
        // A second refund after the commission is all returned gives nothing more.
        assertThat(CommissionService.refund(raised, 500, 5000, 0, 0)).isZero();
    }

    @Test
    void theCapAppliesToRefundsAndAFixedFeeIsNotReturned() {
        PlatformSettings all = settings(CommissionScope.ALL);
        assertThat(CommissionService.refund(all, 400_000, 400_000, 0, 5000)).isEqualTo(5000);

        PlatformSettings fixed = settings(CommissionScope.ALL);
        ReflectionTestUtils.setField(fixed, "commissionType", CommissionType.FIXED);
        assertThat(CommissionService.fee(fixed, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(150);
        assertThat(CommissionService.refund(fixed, 5000, 5000, 0, 150)).isZero();
    }
}
