package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.platform.dto.CommissionInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformSettingsPatch;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformSettingsResponse;
import com.turontechnologies.tmedicals.modules.platform.entity.CommissionType;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformSettingsRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Platform settings (contract §16.6, story SA-07). The rules follow {@code savePlatform} in core.ts. */
@Service
@RequiredArgsConstructor
@Transactional
public class PlatformSettingsService {

    static final String INFO_UPDATED = "Platform info updated";
    static final String COMMISSION_CHANGED = "Commission settings changed";

    private final PlatformSettingsRepository settings;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final JsonMapper json;

    @Transactional(readOnly = true)
    public PlatformSettingsResponse get() {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 1, "view platform settings");
        return PlatformSettingsResponse.of(current());
    }

    public PlatformSettingsResponse update(PlatformSettingsPatch in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 2, "edit platform settings");
        if (in.commission() != null) {
            throw new BadRequestException("Save the commission on its own, with PUT /platform/settings/commission.");
        }
        PlatformSettings s = stored();
        Map<String, String> edits = new LinkedHashMap<>();
        edits.put("name", in.name());
        edits.put("legalName", in.legalName());
        edits.put("rcNumber", in.rcNumber());
        edits.put("supportEmail", in.supportEmail() == null ? null : in.supportEmail().trim().toLowerCase(Locale.ROOT));
        edits.put("supportPhone", in.supportPhone());
        edits.put("website", in.website());
        edits.put("address", in.address());
        edits.put("currency", in.currency());
        edits.put("timezone", in.timezone());
        Map<String, String> before = details(s);
        List<FieldChange> changes = new ArrayList<>();
        edits.forEach((field, value) -> {
            if (value == null || value.trim().equals(before.get(field))) return;
            changes.add(new FieldChange(field, before.get(field), value.trim()));
            s.setDetail(field, value.trim());
        });
        long reg = in.defaultRegFee() == null ? s.getDefaultRegFee() : in.defaultRegFee();
        long general = in.defaultGeneral() == null ? s.getDefaultGeneral() : in.defaultGeneral();
        if (reg != s.getDefaultRegFee()) changes.add(new FieldChange("defaultRegFee", s.getDefaultRegFee(), reg));
        if (general != s.getDefaultGeneral()) changes.add(new FieldChange("defaultGeneral", s.getDefaultGeneral(), general));
        s.setDefaultFees(reg, general);
        if (!changes.isEmpty()) audit.record(null, INFO_UPDATED, "Platform", "platform", changes);
        return PlatformSettingsResponse.of(s);
    }

    public PlatformSettingsResponse commission(CommissionInput in) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 3, "change the commission");
        PlatformSettings s = stored();
        BigDecimal rate = in.rate() == null ? s.getCommissionRate() : in.rate();
        long cap = in.cap() == null ? 0 : in.cap();
        long fixed = in.fixed() == null ? s.getCommissionFixed() : in.fixed();
        boolean percent = in.type() == CommissionType.PERCENT;
        boolean rateOk = rate.signum() >= 0 && rate.compareTo(BigDecimal.valueOf(100)) <= 0 && (!percent || rate.signum() > 0);
        if (!rateOk) throw new BadRequestException("Enter a rate between 0 and 100%.");
        if (rate.stripTrailingZeros().scale() > 2) throw new BadRequestException("Use at most two decimal places for the rate.");
        if (cap < 0) throw new BadRequestException("The cap can’t be negative. Leave it empty for no cap.");
        if (fixed < 0 || (!percent && fixed == 0)) throw new BadRequestException("Enter the fee per payment.");

        String from = commissionJson(PlatformSettingsResponse.of(s).commission());
        s.setCommission(in.type(), rate.setScale(2), cap, fixed, in.appliesTo(), in.settlement());
        String to = commissionJson(PlatformSettingsResponse.of(s).commission());
        if (!Objects.equals(from, to)) {
            audit.record(null, COMMISSION_CHANGED, "Platform", "platform",
                    List.of(new FieldChange("commission", from, to)));
        }
        return PlatformSettingsResponse.of(s);
    }

    /** The fees a new hospital starts with, in naira. */
    public record DefaultFees(long registration, long general) {}

    /** No permission check: hospital onboarding uses it. */
    @Transactional(readOnly = true)
    public DefaultFees defaultFees() {
        PlatformSettings s = current();
        return new DefaultFees(s.getDefaultRegFee(), s.getDefaultGeneral());
    }

    /** The currency a new hospital gets when onboarding leaves it out. No permission check. */
    @Transactional(readOnly = true)
    public String defaultCurrency() {
        return current().getCurrency();
    }

    private PlatformSettings current() {
        return settings.findById(PlatformSettings.ID).orElseGet(PlatformSettings::defaults);
    }

    /** The row to change. Migration V2 creates it; a test database may not have it yet. */
    private PlatformSettings stored() {
        return settings.findById(PlatformSettings.ID).orElseGet(() -> settings.save(PlatformSettings.defaults()));
    }

    private String commissionJson(PlatformSettingsResponse.Commission c) {
        return json.writeValueAsString(c);
    }

    private static Map<String, String> details(PlatformSettings s) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("name", s.getName());
        m.put("legalName", s.getLegalName());
        m.put("rcNumber", s.getRcNumber());
        m.put("supportEmail", s.getSupportEmail());
        m.put("supportPhone", s.getSupportPhone());
        m.put("website", s.getWebsite());
        m.put("address", s.getAddress());
        m.put("currency", s.getCurrency());
        m.put("timezone", s.getTimezone());
        return m;
    }
}
