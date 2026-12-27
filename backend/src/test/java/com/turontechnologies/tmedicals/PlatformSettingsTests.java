package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.fees.service.FeesService;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Platform settings (contract §16.6). The settings are shared by every test class, so each test puts the seeded
 * values back when it ends.
 */
class PlatformSettingsTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String BASE = API + "/platform/settings";

    @Autowired private FeesService fees;

    @AfterEach
    void restoreSeededSettings() throws Exception {
        String owner = superWith(Map.of(PlatformArea.SETTINGS, 3));
        send(put(BASE + "/commission"), owner, Map.of("type", "percent", "rate", 2.5, "cap", 5000, "fixed", 150,
                "appliesTo", "All hospital payments", "settlement", "Weekly")).andExpect(status().isOk());
        Map<String, Object> seed = new HashMap<>();
        seed.put("name", "T-Medical");
        seed.put("supportEmail", "support@tmedical.ng");
        seed.put("address", "12B Admiralty Way, Lekki Phase 1, Lagos");
        seed.put("currency", "NGN");
        seed.put("timezone", "Africa/Lagos");
        seed.put("defaultRegFee", 2000);
        seed.put("defaultGeneral", 5000);
        send(patch(BASE), owner, seed).andExpect(status().isOk());
    }

    @Test
    void detailsAndDefaultFeesAreEditedAndLogged() throws Exception {
        JsonNode s = data(send(get(BASE), superWith(Map.of(PlatformArea.SETTINGS, 1)), null).andExpect(status().isOk()));
        assertThat(s.get("name").asString()).isEqualTo("T-Medical");
        assertThat(s.get("legalName").asString()).isEqualTo("T-Medical Technologies Ltd");
        assertThat(s.get("timezone").asString()).isEqualTo("Africa/Lagos");
        assertThat(s.get("defaultRegFee").asLong()).isEqualTo(2000);
        assertThat(s.get("defaultGeneral").asLong()).isEqualTo(5000);
        JsonNode c = s.get("commission");
        assertThat(c.get("type").asString()).isEqualTo("percent");
        assertThat(c.get("rate").asDouble()).isEqualTo(2.5);
        assertThat(c.get("cap").asLong()).isEqualTo(5000);
        assertThat(c.get("appliesTo").asString()).isEqualTo("All hospital payments");
        assertThat(c.get("settlement").asString()).isEqualTo("Weekly");

        String editor = superWith(Map.of(PlatformArea.SETTINGS, 2));
        String reader = superWith(Map.of(PlatformArea.SETTINGS, 1));
        JsonNode saved = data(send(patch(BASE), editor, Map.of("supportEmail", "  Help@TMedical.ng ",
                        "address", " 3 Marina, Lagos ", "currency", "GHS", "defaultRegFee", 3000,
                        "defaultGeneral", 6500))
                .andExpect(status().isOk()));
        assertThat(saved.get("supportEmail").asString()).isEqualTo("help@tmedical.ng");
        assertThat(saved.get("address").asString()).isEqualTo("3 Marina, Lagos");
        assertThat(saved.get("currency").asString()).isEqualTo("GHS");
        assertThat(saved.get("name").asString()).isEqualTo("T-Medical");
        send(get(API + "/platform/audit?where=platform"), reader, null)
                .andExpect(jsonPath("$.data.content[0].action").value("Platform info updated"))
                .andExpect(jsonPath("$.data.content[0].changes[*].field", hasItem("supportEmail")))
                .andExpect(jsonPath("$.data.content[0].changes[*].field", hasItem("defaultRegFee")));

        // A hospital activated for the first time now starts with the new fees; hospitals that exist keep theirs.
        int k = SEQ.incrementAndGet();
        String newCode = "QS" + (char) ('A' + k);
        String onboarder = superAdmin();
        String newHospital = data(send(post(API + "/platform/hospitals"), onboarder,
                        hospitalBody(newCode, "sdefaults%d@hospital.test".formatted(k)))
                .andExpect(status().isCreated())).get("id").asString();
        send(put(API + "/platform/hospitals/" + newHospital + "/status"), onboarder, Map.of("status", "Active"))
                .andExpect(status().isOk());
        assertThat(fees.registrationFee(newHospital)).isEqualTo(3000);
        assertThat(fees.bookableConsultType(newHospital, "general").orElseThrow().fee()).isEqualTo(6500);
        assertThat(fees.registrationFee(hospitalId)).isEqualTo(2000);
        send(get(API + "/platform/hospitals/" + newHospital), onboarder, null)
                .andExpect(jsonPath("$.data.currency").value("GHS"));

        send(patch(BASE), editor, Map.of("supportEmail", "not-an-email")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.supportEmail").value("Check the support email address."));
        send(patch(BASE), editor, Map.of("name", "  ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.name").value("Enter the platform name."));
        send(patch(BASE), editor, Map.of("timezone", "Europe/London")).andExpect(status().isBadRequest());
        send(patch(BASE), editor, Map.of("defaultRegFee", -1)).andExpect(status().isBadRequest());
        send(patch(BASE), editor, Map.of("commission", Map.of("type", "fixed", "fixed", 100)))
                .andExpect(status().isBadRequest());
        send(patch(BASE), superWith(Map.of(PlatformArea.SETTINGS, 1)), Map.of("name", "X"))
                .andExpect(status().isForbidden());
        send(get(BASE), superWith(Map.of(PlatformArea.FINANCE, 3)), null).andExpect(status().isForbidden());
        send(get(BASE), admin, null).andExpect(status().isForbidden());
    }

    @Test
    void aNewCommissionAppliesToNewPaymentsOnly() throws Exception {
        paidPatient("Bisi Ola", "0803 950 0001"); // ₦2,000 at 2.5% earns ₦50
        String owner = superWith(Map.of(PlatformArea.SETTINGS, 3));
        String reader = superWith(Map.of(PlatformArea.SETTINGS, 1));
        JsonNode saved = data(send(put(BASE + "/commission"), owner, Map.of("type", "fixed", "fixed", 200,
                        "appliesTo", "All hospital payments", "settlement", "Monthly"))
                .andExpect(status().isOk()));
        JsonNode c = saved.get("commission");
        assertThat(c.get("type").asString()).isEqualTo("fixed");
        assertThat(c.get("fixed").asLong()).isEqualTo(200);
        assertThat(c.get("rate").asDouble()).isEqualTo(2.5);
        assertThat(c.get("cap").asLong()).isZero();
        assertThat(c.get("settlement").asString()).isEqualTo("Monthly");
        send(get(API + "/platform/audit?where=platform"), reader, null)
                .andExpect(jsonPath("$.data.content[0].action").value("Commission settings changed"));

        paidPatient("Chidi Obi", "0803 950 0002"); // now a flat ₦200
        String finance = superWith(Map.of(PlatformArea.FINANCE, 1));
        long month = -1;
        for (JsonNode r : data(send(get(API + "/platform/finance"), finance, null)).get("byHospital")) {
            if (r.get("hospital").get("id").asString().equals(hospitalId)) month = r.get("month").asLong();
        }
        assertThat(month).isEqualTo(250);
        JsonNode sentence = data(send(get(API + "/platform/finance"), finance, null)).get("commissionLong");
        assertThat(sentence.asString()).isEqualTo("T-Medical earns a flat ₦200 on every payment hospitals receive.");

        Map<String, Object> percent = new HashMap<>(Map.of("type", "percent", "cap", 0,
                "appliesTo", "Online payments only", "settlement", "Daily"));
        percent.put("rate", 0);
        send(put(BASE + "/commission"), owner, percent).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Enter a rate between 0 and 100%."));
        percent.put("rate", 100.5);
        send(put(BASE + "/commission"), owner, percent).andExpect(status().isBadRequest());
        percent.put("rate", 1.255);
        send(put(BASE + "/commission"), owner, percent).andExpect(status().isBadRequest());
        percent.put("rate", 1.5);
        percent.put("cap", -1);
        send(put(BASE + "/commission"), owner, percent).andExpect(status().isBadRequest());
        send(put(BASE + "/commission"), owner, Map.of("type", "fixed", "fixed", 0,
                        "appliesTo", "All hospital payments", "settlement", "Weekly"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Enter the fee per payment."));
        send(put(BASE + "/commission"), owner, Map.of("type", "percent", "rate", 1.5)).andExpect(status().isBadRequest());
        send(put(BASE + "/commission"), owner, Map.of("type", "percent", "rate", 1.5,
                "appliesTo", "Some payments", "settlement", "Weekly")).andExpect(status().isBadRequest());

        percent.put("cap", 2000);
        JsonNode online = data(send(put(BASE + "/commission"), owner, percent).andExpect(status().isOk()))
                .get("commission");
        assertThat(online.get("rate").asDouble()).isEqualTo(1.5);
        assertThat(online.get("fixed").asLong()).isEqualTo(200);
        assertThat(online.get("appliesTo").asString()).isEqualTo("Online payments only");

        send(put(BASE + "/commission"), superWith(Map.of(PlatformArea.SETTINGS, 2)), percent)
                .andExpect(status().isForbidden());
    }

    private String superWith(Map<PlatformArea, Integer> perms) throws Exception {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(new PlatformRole("PR-S" + k, "Settings " + k, null, false, perms));
        SuperAdmin a = new SuperAdmin("SA-S" + k, "Settings " + k, "settings%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
