package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.platform.entity.CommissionScope;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.SettlementCycle;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * The whole commission (§16.6). {@code rate} is a percentage; {@code cap} 0 or left out means no cap. The field the
 * chosen type doesn't use may be left out, and then keeps its saved value.
 */
public record CommissionInput(
        @NotNull(message = "Choose a percentage or a fixed fee.") CommissionType type,
        BigDecimal rate,
        Long cap,
        Long fixed,
        @NotNull(message = "Choose which payments the commission applies to.") CommissionScope appliesTo,
        @NotNull(message = "Choose how often commission is settled.") SettlementCycle settlement) {}
