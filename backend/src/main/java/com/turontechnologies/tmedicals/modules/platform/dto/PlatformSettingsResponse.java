package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.platform.entity.CommissionScope;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import com.turontechnologies.tmedicals.modules.platform.entity.SettlementCycle;

/** {@code Platform} in the contract (§16.6). Money is whole naira. */
public record PlatformSettingsResponse(String name, String legalName, String rcNumber, String supportEmail,
        String supportPhone, String website, String address, String currency, String timezone, Commission commission,
        long defaultRegFee, long defaultGeneral) {

    /** {@code rate} is a percentage, such as 2.5. {@code cap} 0 means no cap. */
    public record Commission(CommissionType type, double rate, long cap, long fixed, CommissionScope appliesTo,
            SettlementCycle settlement) {}

    public static PlatformSettingsResponse of(PlatformSettings s) {
        return new PlatformSettingsResponse(s.getName(), s.getLegalName(), s.getRcNumber(), s.getSupportEmail(),
                s.getSupportPhone(), s.getWebsite(), s.getAddress(), s.getCurrency(), s.getTimezone(),
                new Commission(s.getCommissionType(), s.getCommissionRate().doubleValue(), s.getCommissionCap(),
                        s.getCommissionFixed(), s.getCommissionAppliesTo(), s.getCommissionSettlement()),
                s.getDefaultRegFee(), s.getDefaultGeneral());
    }
}
