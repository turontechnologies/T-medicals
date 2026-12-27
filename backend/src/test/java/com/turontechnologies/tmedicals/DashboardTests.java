package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** The hospital dashboard (contract §4.1). */
class DashboardTests extends HospitalApiTestBase {

    @Autowired private HospitalCalendar calendar;

    @Test
    void theAdminSeesEveryPartInTheScreensOrder() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3), Set.of(Department.CONSULTATION));
        String doctorId = lastStaffId;
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(Map.of("date", calendar.today().toString(),
                        "staffId", doctorId, "start", "08:00", "end", "16:00"))))
                .andExpect(status().isOk());

        register(admin, patient("Bola Ade", "0803 800 0001")).andExpect(status().isCreated());
        String paid = paidPatient("Chidi Okeke", "0803 800 0002");
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", paid, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());

        JsonNode d = data(send(get(API + "/dashboard"), admin, null).andExpect(status().isOk()));
        assertThat(d.get("greetingName").asString()).isEqualTo("Ada");
        assertThat(d.get("hospitalName").asString()).isEqualTo("Hospital " + code);
        send(get(API + "/dashboard"), admin, null)
                .andExpect(jsonPath("$.data.tiles[*].key",
                        contains("registered", "queue", "seen", "dispense", "lab", "collected")))
                .andExpect(jsonPath("$.data.tiles[0].value").value(2))
                .andExpect(jsonPath("$.data.tiles[0].sub").value("1 awaiting fee payment"))
                .andExpect(jsonPath("$.data.tiles[0].href").value("/patients"))
                .andExpect(jsonPath("$.data.tiles[0].money").doesNotExist())
                .andExpect(jsonPath("$.data.tiles[1].value").value(1))
                .andExpect(jsonPath("$.data.tiles[1].sub").value("0 for you or any doctor"))
                .andExpect(jsonPath("$.data.tiles[2].sub").value("0 in progress now"))
                .andExpect(jsonPath("$.data.tiles[5].value").value(7000))
                .andExpect(jsonPath("$.data.tiles[5].money").value(true))
                .andExpect(jsonPath("$.data.tiles[5].sub").value("2 payments"))
                .andExpect(jsonPath("$.data.queue", hasSize(1)))
                .andExpect(jsonPath("$.data.queue[0].patient.id").value(paid))
                .andExpect(jsonPath("$.data.queue[0].doctor.id").value(doctorId))
                .andExpect(jsonPath("$.data.queue[0].status").value("Waiting"))
                .andExpect(jsonPath("$.data.attention[*].text", hasItem("1 bill from today still to be paid")))
                .andExpect(jsonPath("$.data.recentActivity", hasSize(8)))
                .andExpect(jsonPath("$.data.recentActivity[*].action", not(hasItem("Bill created"))))
                .andExpect(jsonPath("$.data.recentActivity[*].patient.name", hasItem("Chidi Okeke")))
                .andExpect(jsonPath("$.data.onDuty.count").value(1))
                .andExpect(jsonPath("$.data.onDuty.bands", hasSize(1)))
                .andExpect(jsonPath("$.data.onDuty.bands[0].band").value("M"))
                .andExpect(jsonPath("$.data.onDuty.bands[0].label").value("Morning"))
                .andExpect(jsonPath("$.data.onDuty.bands[0].people[0].staff.id").value(doctorId))
                .andExpect(jsonPath("$.data.onDuty.bands[0].people[0].label").value("8am – 4pm"));

        // The doctor counts only their own and unassigned patients, and sees only consultation parts.
        send(get(API + "/dashboard"), doctor, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tiles[*].key", contains("queue", "seen")))
                .andExpect(jsonPath("$.data.tiles[0].sub").value("1 for you or any doctor"))
                .andExpect(jsonPath("$.data.queue[0].patient.id").value(paid));
        send(get(API + "/dashboard"), staffToken(Map.of(Module.CONSULTATION, 3)), null)
                .andExpect(jsonPath("$.data.tiles[0].value").value(0))
                .andExpect(jsonPath("$.data.queue", hasSize(0)));
    }

    @Test
    void attentionListsWhatThisPersonShouldActOnInOrder() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3), Set.of(Department.CONSULTATION));
        String doctorId = lastStaffId;
        String pharmacist = staffToken(Map.of(Module.PHARMACY, 2));
        String far = calendar.today().plusYears(2).toString();
        String amoxicillin = drug("Amoxicillin 500 mg", 200, 100, 10, far);
        String augmentin = drug("Co-amoxiclav 625 mg", 300, 2, 10, far);

        Map<String, Object> body = patient("Femi Bello", "0803 800 0003");
        body.put("allergies", List.of());
        JsonNode created = data(register(admin, body).andExpect(status().isCreated()));
        String registration = created.get("bill").get("id").asString();
        pay(admin, registration, 2000, "Cash", null).andExpect(status().isOk());
        String patientId = created.get("patient").get("id").asString();
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        String cn = booked.get("consultation").get("id").asString();
        send(post(API + "/consultations/" + cn + "/start"), doctor, null).andExpect(status().isOk());
        String taskId = data(send(post(API + "/consultations/" + cn + "/complete"), doctor, Map.of(
                        "notes", Map.of("diagnosis", "Malaria"), "prescription", List.of(Map.of("drugId", amoxicillin,
                                "qty", 10, "dose", "1 tab", "freq", "Twice daily", "duration", "5 days"))))
                .andExpect(status().isOk())).get("pharmacyTask").get("id").asString();
        send(post(API + "/pharmacy/tasks/" + taskId + "/items/0/substitution"), pharmacist,
                Map.of("drugId", augmentin, "reason", "Out of stock")).andExpect(status().isOk());

        send(get(API + "/dashboard"), doctor, null)
                .andExpect(jsonPath("$.data.attention", hasSize(1)))
                .andExpect(jsonPath("$.data.attention[0].tone").value("violet"))
                .andExpect(jsonPath("$.data.attention[0].text")
                        .value("Pharmacy asks to swap Amoxicillin 500 mg for Co-amoxiclav 625 mg (Femi Bello)"))
                .andExpect(jsonPath("$.data.attention[0].link.type").value("pharmacyTask"))
                .andExpect(jsonPath("$.data.attention[0].link.id").value(taskId));
        send(get(API + "/dashboard"), pharmacist, null)
                .andExpect(jsonPath("$.data.tiles[*].key", contains("dispense")))
                .andExpect(jsonPath("$.data.attention[0].text").value("1 drug low, out of stock or expired"))
                .andExpect(jsonPath("$.data.attention[0].link.type").value("inventory"))
                .andExpect(jsonPath("$.data.attention[0].link.id").doesNotExist());

        send(post(API + "/bills/" + registration + "/refund"), admin, Map.of("amount", 500, "reason", "Charged twice"))
                .andExpect(status().isOk());
        register(admin, patient("Gbenga Ojo", "0803 800 0004")).andExpect(status().isCreated());
        JsonNode attention = data(send(get(API + "/dashboard"), admin, null)).get("attention");
        List<String> texts = new ArrayList<>();
        attention.forEach(a -> texts.add(a.get("text").asString()));
        assertThat(texts).containsExactly("1 drug low, out of stock or expired",
                "Refund of ₦500 on " + registration + " needs approval", "2 bills from today still to be paid");
        assertThat(attention.get(1).get("tone").asString()).isEqualTo("danger");
        assertThat(attention.get(1).get("link").get("id").asString()).isEqualTo(registration);
        assertThat(attention.get(2).get("link").get("type").asString()).isEqualTo("transactions");
    }

    @Test
    void aReceptionistSeesOnlyTheirPartsAndSuperAdminsHaveNoDashboard() throws Exception {
        String clerk = staffToken(Map.of(Module.PATIENTS, 2));
        send(get(API + "/dashboard"), clerk, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.greetingName").value("Staff"))
                .andExpect(jsonPath("$.data.tiles[*].key", contains("registered")))
                .andExpect(jsonPath("$.data.queue").doesNotExist())
                .andExpect(jsonPath("$.data.attention", hasSize(0)))
                .andExpect(jsonPath("$.data.recentActivity").isArray())
                .andExpect(jsonPath("$.data.onDuty.count").value(0))
                .andExpect(jsonPath("$.data.onDuty.bands", hasSize(0)));
        send(get(API + "/dashboard"), superAdmin(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only hospital staff have a dashboard."));
        send(get(API + "/dashboard"), null, null).andExpect(status().isUnauthorized());
    }

    private String drug(String name, long price, int qty, int reorder, String expiry) throws Exception {
        Map<String, Object> d = new HashMap<>(Map.of("name", name, "category", "Antibiotics", "unit", "tablet",
                "price", price, "qty", qty, "reorder", reorder, "expiry", expiry));
        return data(send(post(API + "/pharmacy/drugs"), admin, d).andExpect(status().isCreated())).get("id").asString();
    }
}
