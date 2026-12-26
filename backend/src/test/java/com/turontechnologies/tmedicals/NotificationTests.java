package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.mail.repository.OutboxEmailRepository;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Notifications (contract §14): who gets told what, and reading them. */
class NotificationTests extends HospitalApiTestBase {

    @Autowired OutboxEmailRepository outbox;

    private String doctor;
    private String doctorId;

    @BeforeEach
    void people() throws Exception {
        doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        doctorId = lastStaffId;
    }

    @Test
    void aPaidConsultationTellsItsDoctorAndEachPersonReadsOnlyTheirOwn() throws Exception {
        String patientId = paidPatient("Amaka Obi", "0803 400 0001");
        String consultationId = paidConsultation(patientId);

        JsonNode list = data(send(get(API + "/notifications"), doctor, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.unread").value(1))
                .andExpect(jsonPath("$.data.types[0]").value("consult")));
        JsonNode n = list.get("content").get(0);
        assertThat(n.get("id").asString()).startsWith("NT-");
        assertThat(n.get("text").asString()).isEqualTo("Amaka Obi is in the consultation queue");
        assertThat(n.get("link").get("type").asString()).isEqualTo("consultation");
        assertThat(n.get("link").get("id").asString()).isEqualTo(consultationId);
        assertThat(n.get("read").asBoolean()).isFalse();
        assertThat(n.get("email").asBoolean()).isFalse();
        String id = n.get("id").asString();

        // Someone else can't see or read it.
        String other = staffToken(Map.of(Module.CONSULTATION, 3), Set.of(Department.CONSULTATION));
        send(get(API + "/notifications"), other, null).andExpect(jsonPath("$.data.content", hasSize(0)));
        send(post(API + "/notifications/" + id + "/read"), other, null).andExpect(status().isNotFound());

        send(get(API + "/notifications/unread-count"), doctor, null).andExpect(jsonPath("$.data.unread").value(1));
        send(post(API + "/notifications/" + id + "/read"), doctor, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unread").value(0));
        send(get(API + "/notifications?show=unread"), doctor, null).andExpect(jsonPath("$.data.content", hasSize(0)));
        send(get(API + "/notifications?show=all"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].read").value(true));
        send(get(API + "/notifications?show=later"), doctor, null).andExpect(status().isBadRequest());
        send(get(API + "/notifications?type=spam"), doctor, null).andExpect(status().isBadRequest());
    }

    @Test
    void refundsGoToFinanceManagersByEmailAndTheAnswerGoesBackToTheRequester() throws Exception {
        JsonNode created = data(register(admin, patient("Bola Ade", "0803 400 0002")).andExpect(status().isCreated()));
        String bill = created.get("bill").get("id").asString();
        pay(admin, bill, 2000, "Cash", null).andExpect(status().isOk());
        String clerk = staffToken(Map.of(Module.FINANCE, 2));
        String manager = staffToken(Map.of(Module.FINANCE, 3));

        send(post(API + "/bills/" + bill + "/refund"), clerk, Map.of("amount", 1500, "reason", "Charged twice"))
                .andExpect(status().isOk());
        String text = "Refund of ₦1,500 on " + bill + " needs approval";
        for (String token : List.of(manager, admin)) {
            send(get(API + "/notifications?type=bill"), token, null)
                    .andExpect(jsonPath("$.data.content[0].text").value(text))
                    .andExpect(jsonPath("$.data.content[0].email").value(true))
                    .andExpect(jsonPath("$.data.content[0].link.id").value(bill));
        }
        send(get(API + "/notifications"), clerk, null).andExpect(jsonPath("$.data.content", hasSize(0)));
        assertThat(outbox.findAll()).filteredOn(e -> e.getSubject().equals(text)).hasSize(2);

        send(post(API + "/bills/" + bill + "/refund/decision"), manager, Map.of("approve", true))
                .andExpect(status().isOk());
        send(get(API + "/notifications"), clerk, null)
                .andExpect(jsonPath("$.data.content[0].text").value("Refund of ₦1,500 on " + bill + " approved"))
                .andExpect(jsonPath("$.data.content[0].email").value(false));

        send(post(API + "/notifications/read-all"), manager, null).andExpect(jsonPath("$.data.unread").value(0));
    }

    @Test
    void pharmacyHearsAboutNewAndPaidPrescriptionsAndTheDoctorAboutSubstitutions() throws Exception {
        String pharmacist = staffToken(Map.of(Module.PHARMACY, 2));
        String pharmacistId = lastStaffId;
        String stockManager = staffToken(Map.of(Module.PHARMACY, 3));
        String far = LocalDate.now().plusYears(2).toString();
        String para = drug("Paracetamol 500 mg", 50, 12, 10, far);
        String ibu = drug("Ibuprofen 400 mg", 80, 50, 5, far);

        Map<String, Object> body = patient("Chika Eze", "0803 400 0003");
        body.put("allergies", List.of());
        JsonNode created = data(register(admin, body).andExpect(status().isCreated()));
        pay(admin, created.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        String patientId = created.get("patient").get("id").asString();

        JsonNode task = data(send(post(API + "/consultations/" + paidConsultation(patientId) + "/complete"), doctor,
                        Map.of("notes", Map.of("diagnosis", "Headache"), "prescription",
                                List.of(Map.of("drugId", para, "qty", 4, "dose", "1 tab", "freq", "Twice daily",
                                        "duration", "2 days"))))
                .andExpect(status().isOk())).get("pharmacyTask");
        String taskId = task.get("id").asString();
        send(get(API + "/notifications?type=pharmacy"), pharmacist, null)
                .andExpect(jsonPath("$.data.content[0].text").value("New prescription for Chika Eze"))
                .andExpect(jsonPath("$.data.content[0].link.type").value("pharmacyTask"));

        send(post(API + "/pharmacy/tasks/" + taskId + "/items/0/substitution"), pharmacist,
                Map.of("drugId", ibu, "reason", "Out of paracetamol")).andExpect(status().isOk());
        send(get(API + "/notifications?type=pharmacy"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].text")
                        .value("Pharmacy asks to substitute Paracetamol 500 mg with Ibuprofen 400 mg for Chika Eze"))
                .andExpect(jsonPath("$.data.content[0].email").value(true));
        send(post(API + "/pharmacy/tasks/" + taskId + "/items/0/substitution/decision"), doctor, Map.of("approve", false))
                .andExpect(status().isOk());
        send(get(API + "/notifications"), pharmacist, null)
                .andExpect(jsonPath("$.data.content[0].text").value("Rejected: substitute for Chika Eze"));
        assertThat(pharmacistId).isNotBlank();

        pay(admin, task.get("billId").asString(), 200, "Cash", null).andExpect(status().isOk());
        send(get(API + "/notifications"), pharmacist, null)
                .andExpect(jsonPath("$.data.content[0].text").value("Prescription " + taskId + " is paid and ready to dispense"));

        // Stock 12, reorder 10: handing over 4 takes it below the reorder level, once.
        send(post(API + "/pharmacy/tasks/" + taskId + "/dispense"), pharmacist, Map.of("quantities", Map.of("0", 4)))
                .andExpect(status().isOk());
        send(get(API + "/notifications"), stockManager, null)
                .andExpect(jsonPath("$.data.content[*].text", hasItem("Paracetamol 500 mg is low: 8 tablet left")))
                .andExpect(jsonPath("$.data.content[?(@.link.type == 'inventory')]", hasSize(1)));
    }

    @Test
    void theLabHearsAboutRequestsAndTheDoctorAboutCriticalAndCompletedResults() throws Exception {
        String scientist = staffToken(Map.of(Module.LABORATORY, 2));
        String patientId = paidPatient("Dayo Ola", "0803 400 0004");
        JsonNode task = data(send(post(API + "/consultations/" + paidConsultation(patientId) + "/complete"), doctor,
                        Map.of("notes", Map.of("diagnosis", "Fever"), "tests", List.of("mp")))
                .andExpect(status().isOk())).get("labTask");
        String id = task.get("id").asString();
        send(get(API + "/notifications"), scientist, null)
                .andExpect(jsonPath("$.data.content[0].text").value("New lab request for Dayo Ola"));

        pay(admin, task.get("billId").asString(), 2000, "Cash", null).andExpect(status().isOk());
        send(get(API + "/notifications"), scientist, null)
                .andExpect(jsonPath("$.data.content[0].text").value("Lab request " + id + " is paid and ready to start"));

        send(post(API + "/lab/tasks/" + id + "/start"), scientist, null).andExpect(status().isOk());
        send(put(API + "/lab/tasks/" + id + "/tests/0/result"), scientist, Map.of("value", "Seen (+++)", "flag", "Critical"))
                .andExpect(status().isOk());
        send(post(API + "/lab/tasks/" + id + "/complete"), scientist, null).andExpect(status().isOk());

        send(get(API + "/notifications?type=lab"), doctor, null)
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.content[0].text").value("Results ready for Dayo Ola (" + id + ")"))
                .andExpect(jsonPath("$.data.content[1].text").value("Critical result for Dayo Ola: Malaria Parasite Seen (+++)"))
                .andExpect(jsonPath("$.data.content[1].email").value(true));
        assertThat(outbox.findAll()).extracting(e -> e.getSubject())
                .contains("Results ready for Dayo Ola (" + id + ")");
    }

    /* ---------- Helpers ---------- */

    /** A General consultation with this doctor, paid. Returns its ID. */
    private String paidConsultation(String patientId) throws Exception {
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        String id = booked.get("consultation").get("id").asString();
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        return id;
    }

    private String drug(String name, long price, int qty, int reorder, String expiry) throws Exception {
        return data(send(post(API + "/pharmacy/drugs"), admin, Map.of("name", name, "category", "Analgesics",
                        "unit", "tablet", "price", price, "qty", qty, "reorder", reorder, "expiry", expiry))
                .andExpect(status().isCreated())).get("id").asString();
    }
}
