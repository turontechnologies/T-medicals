package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Platform finance (contract §16.5). This test's hospital is new, so its row is exact; platform totals are shared
 * with other test classes, so they are compared as changes.
 */
class PlatformFinanceTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired private HospitalCalendar calendar;

    @Test
    void commissionIsTotalledPerHospitalAndOverTime() throws Exception {
        String viewer = superWith(Map.of(PlatformArea.FINANCE, 1));
        JsonNode before = data(send(get(API + "/platform/finance"), viewer, null).andExpect(status().isOk()));
        long dayBefore = lastPoint(viewer, "daily");

        // ₦2,000 earns ₦50, ₦5,000 earns ₦125, and refunding ₦500 hands back ₦13.
        String patientId = paidPatient("Musa Garba", "0803 940 0001");
        JsonNode booked = data(send(post(API + "/consultations"), admin, Map.of("patientId", patientId, "typeId", "general"))
                .andExpect(status().isCreated()));
        String visitBill = booked.get("bill").get("id").asString();
        pay(admin, visitBill, 5000, "POS", "POS-9").andExpect(status().isOk());
        send(post(API + "/bills/" + visitBill + "/refund"), admin, Map.of("amount", 500, "reason", "Discount"))
                .andExpect(status().isOk());
        send(post(API + "/bills/" + visitBill + "/refund/decision"), staffToken(Map.of(Module.FINANCE, 3)),
                Map.of("approve", true)).andExpect(status().isOk());

        JsonNode after = data(send(get(API + "/platform/finance"), viewer, null).andExpect(status().isOk()));
        assertThat(after.get("commissionLong").asString())
                .isEqualTo("T-Medical earns 2.5% of every payment hospitals receive, capped at ₦5,000 per payment.");
        JsonNode row = rowOf(after, hospitalId);
        assertThat(row.get("hospital").get("code").asString()).isEqualTo(code);
        assertThat(row.get("hospital").get("status").asString()).isEqualTo("Active");
        assertThat(row.get("collectedThisMonth").asLong()).isEqualTo(6500);
        assertThat(row.get("month").asLong()).isEqualTo(162);
        assertThat(row.get("year").asLong()).isEqualTo(162);
        assertThat(row.get("allTime").asLong()).isEqualTo(162);
        JsonNode k0 = before.get("kpis"), k1 = after.get("kpis");
        assertThat(k1.get("month").asLong() - k0.get("month").asLong()).isEqualTo(162);
        assertThat(k1.get("year").asLong() - k0.get("year").asLong()).isEqualTo(162);
        assertThat(k1.get("allTime").asLong() - k0.get("allTime").asLong()).isEqualTo(162);
        assertThat(k1.get("hospitalCollectionsThisMonth").asLong() - k0.get("hospitalCollectionsThisMonth").asLong())
                .isEqualTo(6500);

        List<Long> top = new ArrayList<>();
        boolean listed = false;
        for (JsonNode t : after.get("topThisYear")) {
            top.add(t.get("value").asLong());
            if (t.get("code").asString().equals(code)) listed = t.get("value").asLong() == 162;
        }
        assertThat(listed).isTrue();
        assertThat(top).isSortedAccordingTo((a, b) -> Long.compare(b, a));
        assertThat(after.get("byHospital")).hasSameSizeAs(after.get("topThisYear"));

        assertThat(lastPoint(viewer, "daily") - dayBefore).isEqualTo(162);
        JsonNode weekly = data(send(get(API + "/platform/finance/series?granularity=weekly"), viewer, null));
        assertThat(weekly.get("points")).hasSize(12);
        assertThat(weekly.get("points").get(11).get("tip").asString()).startsWith("Week of ");
        JsonNode monthly = data(send(get(API + "/platform/finance/series"), viewer, null));
        assertThat(monthly.get("granularity").asString()).isEqualTo("monthly");
        assertThat(monthly.get("points").get(11).get("value").asLong()).isEqualTo(k1.get("month").asLong());
        send(get(API + "/platform/finance/series?granularity=yearly"), viewer, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose daily, weekly or monthly."));

        String today = calendar.today().toString();
        send(get(API + "/platform/finance/export"), viewer, null).andExpect(status().isForbidden());
        String exporter = superWith(Map.of(PlatformArea.FINANCE, 2));
        String csv = new String(send(get(API + "/platform/finance/export?from=" + today + "&to=" + today), exporter, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertThat(lines[0]).isEqualTo(
                "\uFEFFTransaction,Date,Hospital,Service,Type,Method,Amount (NGN),Commission (NGN)");
        String name = "Hospital " + code;
        assertThat(csv).contains("," + name + ",Consultation,Refund,Cash,-500,-13\r\n");
        assertThat(csv).contains("," + name + ",Consultation,Payment,POS,5000,125\r\n");
        assertThat(csv).contains("," + name + ",Registration,Payment,Cash,2000,50\r\n");
    }

    @Test
    void financeNeedsFinanceAccess() throws Exception {
        send(get(API + "/platform/finance"), superWith(Map.of(PlatformArea.HOSPITALS, 3)), null)
                .andExpect(status().isForbidden());
        send(get(API + "/platform/finance/series"), admin, null).andExpect(status().isForbidden());
    }

    private long lastPoint(String token, String granularity) throws Exception {
        JsonNode s = data(send(get(API + "/platform/finance/series?granularity=" + granularity), token, null)
                .andExpect(status().isOk()));
        assertThat(s.get("points")).hasSize(30);
        return s.get("points").get(29).get("value").asLong();
    }

    private static JsonNode rowOf(JsonNode finance, String hospital) {
        for (JsonNode r : finance.get("byHospital")) {
            if (r.get("hospital").get("id").asString().equals(hospital)) return r;
        }
        throw new AssertionError("No finance row for " + hospital);
    }

    private String superWith(Map<PlatformArea, Integer> perms) throws Exception {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(new PlatformRole("PR-F" + k, "Finance " + k, null, false, perms));
        SuperAdmin a = new SuperAdmin("SA-F" + k, "Finance " + k, "finance%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
