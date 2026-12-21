package com.turontechnologies.tmedicals.modules.platform.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** T-Medical's own settings. There is exactly one row (id 1), created by migration V2. */
@Entity
@Table(name = "platform_settings")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlatformSettings {

    public static final int ID = 1;

    @Id
    private Integer id;

    @Column(name = "commission_type", nullable = false)
    private CommissionType commissionType;

    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionRate;

    @Column(name = "commission_cap", nullable = false)
    private long commissionCap;

    @Column(name = "commission_fixed", nullable = false)
    private long commissionFixed;

    @Column(name = "commission_applies_to", nullable = false)
    private CommissionScope commissionAppliesTo;

    @Column(name = "commission_settlement", nullable = false)
    private SettlementCycle commissionSettlement;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    /** For tests and fresh databases without the seeded row. */
    public static PlatformSettings defaults() {
        PlatformSettings s = new PlatformSettings();
        s.id = ID;
        s.commissionType = CommissionType.PERCENT;
        s.commissionRate = new BigDecimal("2.50");
        s.commissionCap = 5000;
        s.commissionFixed = 150;
        s.commissionAppliesTo = CommissionScope.ALL;
        s.commissionSettlement = SettlementCycle.WEEKLY;
        return s;
    }
}
