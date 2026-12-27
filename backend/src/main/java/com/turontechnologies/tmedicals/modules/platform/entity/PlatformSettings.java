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

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName;

    @Column(name = "rc_number", nullable = false, length = 40)
    private String rcNumber;

    @Column(name = "support_email", nullable = false, length = 200)
    private String supportEmail;

    @Column(name = "support_phone", nullable = false, length = 40)
    private String supportPhone;

    @Column(nullable = false, length = 200)
    private String website;

    @Column(nullable = false, length = 400)
    private String address;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 40)
    private String timezone;

    /** Registration fee, in naira, that a new hospital starts with. */
    @Column(name = "default_reg_fee", nullable = false)
    private long defaultRegFee;

    /** General consultation fee, in naira, that a new hospital starts with. */
    @Column(name = "default_general", nullable = false)
    private long defaultGeneral;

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
        s.name = "T-Medical";
        s.legalName = "T-Medical Technologies Ltd";
        s.rcNumber = "RC 1849203";
        s.supportEmail = "support@tmedical.ng";
        s.supportPhone = "0700 863 3425";
        s.website = "https://tmedical.ng";
        s.address = "12B Admiralty Way, Lekki Phase 1, Lagos";
        s.currency = "NGN";
        s.timezone = "Africa/Lagos";
        s.defaultRegFee = 2000;
        s.defaultGeneral = 5000;
        return s;
    }

    /** One of the details fields, by its API name. The caller has validated the value. */
    public void setDetail(String field, String value) {
        switch (field) {
            case "name" -> name = value;
            case "legalName" -> legalName = value;
            case "rcNumber" -> rcNumber = value;
            case "supportEmail" -> supportEmail = value;
            case "supportPhone" -> supportPhone = value;
            case "website" -> website = value;
            case "address" -> address = value;
            case "currency" -> currency = value;
            case "timezone" -> timezone = value;
            default -> throw new IllegalArgumentException(field);
        }
    }

    public void setDefaultFees(long registration, long general) {
        defaultRegFee = registration;
        defaultGeneral = general;
    }

    /** Applies to new transactions only: stored fees never change. */
    public void setCommission(CommissionType type, BigDecimal rate, long cap, long fixed, CommissionScope appliesTo,
            SettlementCycle settlement) {
        commissionType = type;
        commissionRate = rate;
        commissionCap = cap;
        commissionFixed = fixed;
        commissionAppliesTo = appliesTo;
        commissionSettlement = settlement;
    }
}
