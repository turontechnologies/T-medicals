package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The tabs of the platform hospital page (contract §16.3). Each test has its own hospital, so figures are exact. */
class PlatformHospitalTabsTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Test
    void theOverviewAndTabsDescribeOneHospital() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        String approver = staffToken(Map.of(Module.FINANCE, 3));
        String active = paidPatient("Zainab Bello", "0803 920 0001");
        String pending = data(register(admin, patient("Adaeze Nwosu", "0803 920 0002")))
                .get("patient").get("id").asString();
        JsonNode booked = data(send(post(API + "/consultations"), admin, Map.of("patientId", active, "typeId", "general"))
                .andExpect(status().isCreated()));
        String consultation = booked.get("consultation").get("id").asString();
        String visitBill = booked.get("bill").get("id").asString();
        pay(admin, visitBill, 5000, "POS", "POS-77").andExpect(status().isOk());
        send(post(API + "/consultations/" + consultation + "/start"), doctor, null).andExpect(status().isOk());
        send(post(API + "/consultations/" + consultation + "/complete"), doctor,
                Map.of("notes", Map.of("diagnosis", "Malaria", "complaint", "Fever"))).andExpect(status().isOk());
        send(post(API + "/bills/" + visitBill + "/refund"), admin, Map.of("amount", 500, "reason", "Discount"))
                .andExpect(status().isOk());
        send(post(API + "/bills/" + visitBill + "/refund/decision"), approver, Map.of("approve", true))
                .andExpect(status().isOk());

        String all = superWith(Map.of(PlatformArea.HOSPITALS, 1, PlatformArea.PATIENTS, 1, PlatformArea.FINANCE, 1));
        String base = API + "/platform/hospitals/" + hospitalId;

        // Commission is 2.5%: ₦50 on ₦2,000, ₦125 on ₦5,000, and ₦13 back on the ₦500 refund.
        JsonNode o = data(send(get(base + "/overview"), all, null).andExpect(status().isOk()));
        assertThat(o.get("details").get("patients").asLong()).isEqualTo(2);
        assertThat(o.get("details").get("activeStaff").asLong()).isEqualTo(3);
        assertThat(o.get("details").get("consultationsCompleted").asLong()).isEqualTo(1);
        assertThat(o.get("details").get("collectedThisMonth").asLong()).isEqualTo(6500);
        assertThat(o.get("patients").get("total").asLong()).isEqualTo(2);
        assertThat(o.get("patients").get("active").asLong()).isEqualTo(1);
        assertThat(o.get("patients").get("pendingPayment").asLong()).isEqualTo(1);
        assertThat(o.get("patients").get("suspended").asLong()).isZero();
        assertThat(o.get("staff").get("total").asLong()).isEqualTo(3);
        assertThat(o.get("staff").get("activeAccounts").asLong()).isEqualTo(3);
        assertThat(o.get("staff").get("invitedOrDisabled").asLong()).isZero();
        assertThat(o.get("staff").get("doctors").asLong()).isBetween(1L, 2L);
        JsonNode money = o.get("transactions");
        assertThat(money.get("collectedThisMonth").asLong()).isEqualTo(6500);
        assertThat(money.get("collectedAllTime").asLong()).isEqualTo(6500);
        assertThat(money.get("commissionThisMonth").asLong()).isEqualTo(50 + 125 - 13);
        assertThat(money.get("refundsThisMonth").asLong()).isEqualTo(500);
        assertThat(money.get("commissionText").asString()).isEqualTo("2.5% of each payment, up to ₦5,000");
        JsonNode act = o.get("activity");
        assertThat(act.get("eventsThisMonth").asLong()).isPositive();
        assertThat(act.get("lastActivityAt").isNull()).isFalse();
        // The admin, the doctor, the approver, and the Super Admin who onboarded and activated the hospital.
        assertThat(act.get("peopleActiveThisMonth").asLong()).isEqualTo(4);
        assertThat(act.get("recordViewsByTMedical").asLong()).isZero();

        // The hospital itself, and its row in the list, carry the same figures (§16.2).
        JsonNode stats = data(send(get(base), all, null).andExpect(status().isOk())).get("stats");
        assertThat(stats.get("staff").asLong()).isEqualTo(3);
        assertThat(stats.get("patients").asLong()).isEqualTo(2);
        assertThat(stats.get("consultationsCompleted").asLong()).isEqualTo(1);
        assertThat(stats.get("collectedThisMonth").asLong()).isEqualTo(6500);
        assertThat(stats.get("commissionThisMonth").asLong()).isEqualTo(50 + 125 - 13);
        JsonNode row = data(send(get(API + "/platform/hospitals").param("q", code), all, null)
                .andExpect(status().isOk())).get("content").get(0);
        assertThat(row.get("id").asString()).isEqualTo(hospitalId);
        assertThat(row.get("stats")).isEqualTo(stats);

        send(get(base + "/patients"), all, null)
                .andExpect(jsonPath("$.data.content[*].name", contains("Adaeze Nwosu", "Zainab Bello")))
                .andExpect(jsonPath("$.data.content[1].status").value("Active"))
                .andExpect(jsonPath("$.data.content[1].age").isNumber())
                .andExpect(jsonPath("$.data.content[1].registeredAt").exists())
                .andExpect(jsonPath("$.data.content[0].registeredAt").exists())
                .andExpect(jsonPath("$.data.content[1].allergies").doesNotExist());
        send(get(base + "/patients").param("status", "Pending payment"), all, null)
                .andExpect(jsonPath("$.data.content[*].id", contains(pending)));
        send(get(base + "/patients").param("q", "0803 920 0001"), all, null)
                .andExpect(jsonPath("$.data.content[*].id", contains(active)));

        send(get(base + "/staff?q=ada"), all, null)
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].name").value("Ada Admin"))
                .andExpect(jsonPath("$.data.content[0].role.name").value("Global Admin"))
                .andExpect(jsonPath("$.data.content[0].account.status").value("Active"))
                .andExpect(jsonPath("$.data.content[0].nok").doesNotExist());
        send(get(base + "/staff"), all, null).andExpect(jsonPath("$.data.totalElements").value(3));

        send(get(base + "/transactions"), all, null)
                .andExpect(jsonPath("$.data.content", hasSize(3)))
                .andExpect(jsonPath("$.data.content[0].type").value("Refund"))
                .andExpect(jsonPath("$.data.content[0].platformFee").value(-13))
                .andExpect(jsonPath("$.data.content[0].patientName").value("Zainab Bello"));
        send(get(base + "/transactions?method=POS"), all, null)
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].platformFee").value(125));
        send(get(base + "/transactions?billId=" + visitBill), all, null)
                .andExpect(jsonPath("$.data.content", hasSize(2)));

        JsonNode audit = data(send(get(base + "/audit"), all, null).andExpect(status().isOk()));
        assertThat(audit.get("totalElements").asLong()).isEqualTo(act.get("eventsThisMonth").asLong());
        String first = audit.get("content").get(0).get("at").asString();
        String last = audit.get("content").get(audit.get("content").size() - 1).get("at").asString();
        assertThat(first).isGreaterThanOrEqualTo(last);
        send(get(base + "/audit").param("q", active), all, null).andExpect(jsonPath("$.data.content").isNotEmpty());
        send(get(base + "/audit").param("q", "no such thing"), all, null).andExpect(jsonPath("$.data.content", hasSize(0)));

        send(get(API + "/platform/hospitals/H-999/overview"), all, null).andExpect(status().isNotFound());
        send(get(API + "/platform/hospitals/H-999/patients"), all, null).andExpect(status().isNotFound());
    }

    @Test
    void eachTabNeedsItsOwnArea() throws Exception {
        String base = API + "/platform/hospitals/" + hospitalId;
        String hospitalsOnly = superWith(Map.of(PlatformArea.HOSPITALS, 1));
        send(get(base + "/overview"), hospitalsOnly, null).andExpect(status().isOk());
        send(get(base + "/staff"), hospitalsOnly, null).andExpect(status().isOk());
        send(get(base + "/audit"), hospitalsOnly, null).andExpect(status().isOk());
        send(get(base + "/patients"), hospitalsOnly, null).andExpect(status().isForbidden());
        send(get(base + "/transactions"), hospitalsOnly, null).andExpect(status().isForbidden());

        String patientsOnly = superWith(Map.of(PlatformArea.PATIENTS, 1));
        send(get(base + "/patients"), patientsOnly, null).andExpect(status().isOk());
        send(get(base + "/overview"), patientsOnly, null).andExpect(status().isForbidden());
        send(get(base + "/transactions"), superWith(Map.of(PlatformArea.FINANCE, 1)), null).andExpect(status().isOk());
        send(get(base + "/overview"), admin, null).andExpect(status().isForbidden());
    }

    private String superWith(Map<PlatformArea, Integer> perms) throws Exception {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(new PlatformRole("PR-T" + k, "Tabs " + k, null, false, perms));
        SuperAdmin a = new SuperAdmin("SA-T" + k, "Tabs " + k, "tabs%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
