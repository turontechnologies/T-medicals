package com.turontechnologies.tmedicals.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionScope;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The commission rules on payments and refunds. Payments use 2.5% capped at ₦5,000 unless a test says otherwise.
 * Refunds use no settings: they follow what the bill's payments were charged.
 */
class CommissionServiceTest {

    private static PlatformSettings settings(CommissionScope scope) {
        PlatformSettings s = PlatformSettings.defaults();
        ReflectionTestUtils.setField(s, "commissionAppliesTo", scope);
        return s;
    }

    @Test
    void aRefundHandsBackTheSameShareOfTheCommissionAsOfTheMoney() {
        PlatformSettings all = settings(CommissionScope.ALL);
        assertThat(CommissionService.fee(all, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(125);
        // A tenth of the money is a tenth of ₦125: ₦12.50, rounded half up.
        assertThat(CommissionService.refund(500, 5000, 125)).isEqualTo(13);
        // The rest of the money then hands back the rest of the commission, so the two add up to ₦125.
        assertThat(CommissionService.refund(4500, 4500, 112)).isEqualTo(112);
    }

    @Test
    void onOnlinePaymentsOnlyOnlyTheCommissionTakenComesBack() {
        PlatformSettings online = settings(CommissionScope.ONLINE_ONLY);
        assertThat(CommissionService.fee(online, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isZero();
        assertThat(CommissionService.fee(online, 5000, TransactionType.PAYMENT, PaymentMethod.ONLINE)).isEqualTo(125);

        assertThat(CommissionService.refund(500, 5000, 125)).isEqualTo(13);
        // ₦2,000 cash and ₦3,000 online, ₦75 commission: a fifth of the money hands back a fifth of ₦75.
        assertThat(CommissionService.refund(1000, 5000, 75)).isEqualTo(15);
        // Paid in cash: no commission was taken, so none comes back.
        assertThat(CommissionService.refund(1000, 5000, 0)).isZero();
    }

    @Test
    void aCappedPaymentHandsBackItsShareOfTheCappedFee() {
        PlatformSettings all = settings(CommissionScope.ALL);
        assertThat(CommissionService.fee(all, 400_000, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(5000);
        assertThat(CommissionService.refund(400_000, 400_000, 5000)).isEqualTo(5000);
        assertThat(CommissionService.refund(100_000, 400_000, 5000)).isEqualTo(1250);
    }

    @Test
    void nothingComesBackOnceTheCommissionIsReturnedOrWhenNoneWasKept() {
        assertThat(CommissionService.refund(500, 5000, 0)).isZero();
        assertThat(CommissionService.refund(500, 0, 125)).isZero();
        // Never more than is held, even for the whole bill.
        assertThat(CommissionService.refund(9000, 5000, 125)).isEqualTo(125);
    }

    @Test
    void aFlatFeeIsChargedPerPayment() {
        PlatformSettings fixed = settings(CommissionScope.ALL);
        ReflectionTestUtils.setField(fixed, "commissionType", CommissionType.FIXED);
        assertThat(CommissionService.fee(fixed, 5000, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(150);
        assertThat(CommissionService.fee(fixed, 100, TransactionType.PAYMENT, PaymentMethod.CASH)).isEqualTo(100);
    }
}
