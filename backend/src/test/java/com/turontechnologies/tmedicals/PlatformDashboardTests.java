package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The Super Admin dashboard (contract §16.1). Other test classes share the database, so counts are compared as changes. */
class PlatformDashboardTests extends HospitalApiTestBase {

    private static final java.util.concurrent.atomic.AtomicInteger SEQ = new java.util.concurrent.atomic.AtomicInteger();

    @Test
    void theDashboardCountsHospitalsPatientsAndCommission() throws Exception {
        String viewer = dashboardViewer();
        JsonNode before = dashboard(viewer, "");
        assertThat(before.get("commissionText").asString()).isEqualTo("2.5% of each payment, up to ₦5,000");
        assertThat(before.get("revenuePeriod").asString()).isEqualTo("month");
        assertThat(revenueOf(before, hospitalId)).isZero();

        // A payment of ₦2,000 earns 2.5% = ₦50; refunding ₦500 takes back ₦13 (12.5 rounded half up).
        String bill = data(register(admin, patient("Efe Okoro", "0803 910 0001"))).get("bill").get("id").asString();
        pay(admin, bill, 2000, "Cash", null).andExpect(status().isOk());
        JsonNode paid = dashboard(viewer, "");
        assertThat(paid.get("patients").get("total").asLong()).isEqualTo(before.get("patients").get("total").asLong() + 1);
        assertThat(paid.get("patients").get("registeredToday").asLong())
                .isEqualTo(before.get("patients").get("registeredToday").asLong() + 1);
        assertThat(revenueOf(paid, hospitalId)).isEqualTo(50);
        assertThat(paid.get("revenueThisMonth").asLong()).isEqualTo(before.get("revenueThisMonth").asLong() + 50);

        send(post(API + "/bills/" + bill + "/refund"), admin, Map.of("amount", 500, "reason", "Discount"))
                .andExpect(status().isOk());
        send(post(API + "/bills/" + bill + "/refund/decision"), staffToken(Map.of(Module.FINANCE, 3)),
                Map.of("approve", true)).andExpect(status().isOk());
        for (String period : List.of("", "month", "year", "all")) {
            JsonNode d = dashboard(viewer, period);
            assertThat(revenueOf(d, hospitalId)).as(period).isEqualTo(37);
            List<Long> values = new ArrayList<>();
            d.get("revenueByHospital").forEach(r -> values.add(r.get("value").asLong()));
            assertThat(values).as(period).isSortedAccordingTo((a, b) -> Long.compare(b, a));
        }

        // A newly onboarded hospital waits for activation.
        int n = SEQ.incrementAndGet();
        String code = "QD" + (char) ('A' + n / 26) + (char) ('A' + n % 26);
        String pendingId = data(send(post(API + "/platform/hospitals"), superAdmin(),
                        hospitalBody(code, "pd-admin-" + System.nanoTime() + "@hospital.test"))
                .andExpect(status().isCreated())).get("id").asString();
        JsonNode after = dashboard(viewer, "");
        JsonNode h = after.get("hospitals");
        assertThat(h.get("registered").asLong()).isEqualTo(before.get("hospitals").get("registered").asLong() + 1);
        assertThat(h.get("pending").asLong()).isEqualTo(before.get("hospitals").get("pending").asLong() + 1);
        assertThat(h.get("registered").asLong())
                .isEqualTo(h.get("active").asLong() + h.get("pending").asLong() + h.get("suspended").asLong());
        assertThat(h.get("activePercent").asInt())
                .isEqualTo((int) Math.round(h.get("active").asLong() * 100.0 / h.get("registered").asLong()));
        List<String> pendingIds = new ArrayList<>();
        after.get("pendingActivation").forEach(p -> pendingIds.add(p.get("id").asString()));
        assertThat(pendingIds).contains(pendingId).doesNotContain(hospitalId);
        assertThat(revenueOf(after, pendingId)).isZero();

        JsonNode top = after.get("topHospitals");
        assertThat(top.size()).isBetween(1, 6);
        List<String> names = new ArrayList<>();
        top.forEach(t -> names.add(t.get("name").asString()));
        assertThat(names).isSorted();
        assertThat(top.get(0).get("stats").has("staff")).isTrue();
    }

    @Test
    void onlySuperAdminsWithDashboardAccessSeeIt() throws Exception {
        send(get(API + "/platform/dashboard?revenuePeriod=week"), dashboardViewer(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose month, year or all."));
        send(get(API + "/platform/dashboard"), superAdmin(), null).andExpect(status().isForbidden());
        send(get(API + "/platform/dashboard"), admin, null).andExpect(status().isForbidden());
    }

    private JsonNode dashboard(String token, String period) throws Exception {
        String q = period.isEmpty() ? "" : "?revenuePeriod=" + period;
        return data(send(get(API + "/platform/dashboard" + q), token, null).andExpect(status().isOk()));
    }

    private static long revenueOf(JsonNode d, String hospital) {
        for (JsonNode r : d.get("revenueByHospital")) {
            if (r.get("hospitalId").asString().equals(hospital)) return r.get("value").asLong();
        }
        throw new AssertionError("No revenue row for " + hospital);
    }

    private String dashboardViewer() throws Exception {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-D" + k, "Dash " + k, null, false, Map.of(PlatformArea.DASHBOARD, 1)));
        SuperAdmin a = new SuperAdmin("SA-D" + k, "Dash " + k, "dash%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
