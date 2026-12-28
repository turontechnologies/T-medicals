package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.util.HashMap;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Consultations (contract §6): booking, payment, the queue, the doctor's wizard and amendments. */
class ConsultationTests extends HospitalApiTestBase {

    @Test
    void completingAVisitEmailsThePatientEachNewBill() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        String drug = data(send(post(API + "/pharmacy/drugs"), admin, Map.of("name", "Paracetamol 500 mg",
                        "category", "Analgesics", "unit", "tab", "price", 20, "qty", 100, "reorder", 10,
                        "expiry", java.time.LocalDate.now().plusYears(2).toString()))
                .andExpect(status().isCreated())).get("id").asString();
        Map<String, Object> body = patient("Ngozi Eze", "0803 940 0001");
        body.put("email", "ngozi.eze@patient.test");
        JsonNode reg = data(register(admin, body).andExpect(status().isCreated()));
        String patientId = reg.get("patient").get("id").asString();
        pay(admin, reg.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        JsonNode booked = data(send(post(API + "/consultations"), admin, Map.of("patientId", patientId, "typeId", "general"))
                .andExpect(status().isCreated()));
        String id = booked.get("consultation").get("id").asString();
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        Thread.sleep(500); // the payment receipts above go out asynchronously
        org.mockito.Mockito.clearInvocations(mailSender);

        JsonNode done = data(send(post(API + "/consultations/" + id + "/complete"), doctor, Map.of(
                        "notes", Map.of("diagnosis", "Malaria"),
                        "prescription", List.of(Map.of("drugId", drug, "qty", 21, "dose", "1 tab",
                                "freq", "Three times daily", "duration", "7 days")),
                        "tests", List.of("mp")))
                .andExpect(status().isOk()));
        String rxBill = done.get("pharmacyTask").get("billId").asString();
        String labBill = done.get("labTask").get("billId").asString();

        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.timeout(3000).times(2)).send(mail.capture());
        Map<String, String> bySubject = new HashMap<>();
        mail.getAllValues().forEach(m -> {
            assertThat(m.getTo()).containsExactly("ngozi.eze@patient.test");
            bySubject.put(m.getSubject(), m.getText());
        });
        assertThat(bySubject.get("Your pharmacy bill at Hospital " + code))
                .contains("Hello Ngozi Eze,", "Bill " + rxBill, "Paracetamol 500 mg × 21", "Total: ₦420");
        assertThat(bySubject.get("Your laboratory bill at Hospital " + code)).contains("Bill " + labBill, "Malaria Parasite");
        org.mockito.Mockito.clearInvocations(mailSender);
    }

    @Test
    void patientsWithoutEmailGetNoBillEmail() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        String patientId = paidPatient("Bola Ade", "0803 940 0002");
        JsonNode booked = data(send(post(API + "/consultations"), admin, Map.of("patientId", patientId, "typeId", "general"))
                .andExpect(status().isCreated()));
        String id = booked.get("consultation").get("id").asString();
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        Thread.sleep(500);
        org.mockito.Mockito.clearInvocations(mailSender);
        send(post(API + "/consultations/" + id + "/complete"), doctor,
                Map.of("notes", Map.of("diagnosis", "Malaria"), "tests", List.of("mp"))).andExpect(status().isOk());
        Thread.sleep(500);
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.never())
                .send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
    }

    @Test
    void downloadsLetThePageReadTheFileName() throws Exception {
        mvc.perform(get(API + "/bills/export").header("Authorization", "Bearer " + admin)
                        .header("Origin", "http://localhost:3000"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Expose-Headers", org.hamcrest.Matchers.containsString("Content-Disposition")));
    }

    private static final Map<Module, Integer> DOCTOR = Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1);

    /* ---------- Booking and payment ---------- */

    @Test
    void bookingRaisesTheBillAndPayingQueuesThePatient() throws Exception {
        String patientId = paidPatient("Amaka Obi", "0803 100 0001");

        JsonNode booked = data(book(admin, patientId, "general", null).andExpect(status().isCreated()));
        JsonNode c = booked.get("consultation");
        String id = c.get("id").asString();
        assertThat(id).startsWith("CN-");
        assertThat(c.get("status").asString()).isEqualTo("Awaiting payment");
        assertThat(c.get("type").get("fee").asLong()).isEqualTo(5000);
        assertThat(c.get("doctor").isNull()).isTrue();
        assertThat(c.get("patient").get("allergies").get(0).asString()).isEqualTo("Penicillin");
        assertThat(c.get("can").get("pay").asBoolean()).isTrue();
        JsonNode bill = booked.get("bill");
        assertThat(bill.get("service").asString()).isEqualTo("Consultation");
        assertThat(bill.get("lines").get(0).get("desc").asString()).isEqualTo("General consultation");
        assertThat(c.get("billId").asString()).isEqualTo(bill.get("id").asString());

        send(get(API + "/consultations?view=awaiting-payment"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(id)))
                .andExpect(jsonPath("$.data.content[0].balance").value(5000));

        pay(admin, bill.get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());

        send(get(API + "/consultations/" + id), admin, null)
                .andExpect(jsonPath("$.data.status").value("Waiting"))
                .andExpect(jsonPath("$.data.queuedAt").exists())
                .andExpect(jsonPath("$.data.bill.status").value("Fully Paid"));
        send(get(API + "/consultations/counts"), admin, null)
                .andExpect(jsonPath("$.data.queue").value(1))
                .andExpect(jsonPath("$.data.awaitingPayment").value(0))
                .andExpect(jsonPath("$.data.resultsReady", hasSize(0)));
        assertThat(actions(patientId)).contains("Consultation booked");
    }

    @Test
    void bookingIsRefusedForUnreadyPatientsAndBadChoices() throws Exception {
        String unpaid = patientId(register(admin, patient("Bola Ade", "0803 100 0002")));
        book(admin, unpaid, "general", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Finish this patient’s registration payment first."));

        String patientId = paidPatient("Chika Eze", "0803 100 0003");
        book(admin, patientId, "nope", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.typeId").value("Choose an active consultation type."));
        String notDoctor = staffToken(Map.of(Module.CONSULTATION, 1));
        book(admin, patientId, "general", lastStaffId).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.doctorId").value("Choose an active doctor."));

        String first = data(book(admin, patientId, "general", null).andExpect(status().isCreated()))
                .get("consultation").get("id").asString();
        book(admin, patientId, "general", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This patient already has an open consultation (%s).".formatted(first)));

        String noRights = staffToken(Map.of(Module.CONSULTATION, 1, Module.PATIENTS, 1));
        book(noRights, paidPatient("Dayo Ola", "0803 100 0004"), "general", null).andExpect(status().isForbidden());
        assertThat(notDoctor).isNotBlank();
    }

    @Test
    void frontDeskWithPatientsAccessCanBookAndSeesNoClinicalNotes() throws Exception {
        String frontDesk = staffToken(Map.of(Module.PATIENTS, 2, Module.CONSULTATION, 1, Module.FINANCE, 2));
        String patientId = paidPatient("Efe Udo", "0803 100 0005");
        JsonNode c = data(book(frontDesk, patientId, "specialist", null).andExpect(status().isCreated()))
                .get("consultation");
        assertThat(c.has("vitals")).isFalse();
        assertThat(c.has("amendments")).isFalse();
        assertThat(c.get("type").get("fee").asLong()).isEqualTo(12000);
    }

    @Test
    void cancellingTheBillCancelsAConsultationNotYetStarted() throws Exception {
        String patientId = paidPatient("Femi Bello", "0803 100 0006");
        JsonNode booked = data(book(admin, patientId, "general", null));
        String id = booked.get("consultation").get("id").asString();

        cancel(admin, booked.get("bill").get("id").asString()).andExpect(status().isOk());

        send(get(API + "/consultations/" + id), admin, null).andExpect(jsonPath("$.data.status").value("Cancelled"));
        // The patient is free to book again.
        book(admin, patientId, "general", null).andExpect(status().isCreated());
        assertThat(actions(patientId)).contains("Consultation cancelled");
    }

    /* ---------- The doctor ---------- */

    @Test
    void doctorsAreActiveConsultationStaffWithLevelThree() throws Exception {
        staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String doctorId = lastStaffId;
        staffToken(DOCTOR, Set.of(Department.PHARMACY));
        String wrongDepartment = lastStaffId;
        staffToken(Map.of(Module.CONSULTATION, 2), Set.of(Department.CONSULTATION));
        String tooLow = lastStaffId;

        send(get(API + "/consultations/doctors"), admin, null)
                .andExpect(jsonPath("$.data[*].id", hasItem(doctorId)))
                .andExpect(jsonPath("$.data[*].id", not(hasItem(wrongDepartment))))
                .andExpect(jsonPath("$.data[*].id", not(hasItem(tooLow))))
                .andExpect(jsonPath("$.data[0].title").value("Officer"));
    }

    @Test
    void startingNeedsPaymentAndTheRightDoctor() throws Exception {
        String doctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String doctorId = lastStaffId;
        String other = staffToken(DOCTOR, Set.of(Department.CONSULTATION));

        String patientId = paidPatient("Gbenga Ali", "0803 100 0007");
        JsonNode booked = data(book(admin, patientId, "general", doctorId));
        String id = booked.get("consultation").get("id").asString();

        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This consultation isn’t paid yet, so it can’t start."));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());

        // Booked with someone else: another doctor doesn't even see it.
        send(get(API + "/consultations/" + id), other, null).andExpect(status().isNotFound());
        send(get(API + "/consultations?view=queue"), other, null)
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(id))));
        send(get(API + "/consultations?view=queue"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].can.start").value(true));

        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("In progress"))
                .andExpect(jsonPath("$.data.doctor.id").value(doctorId))
                .andExpect(jsonPath("$.data.can.continue").value(true));
        assertThat(actions(patientId)).contains("Consultation started");
    }

    @Test
    void anyDoctorBookingsGoToWhoeverStartsFirst() throws Exception {
        String first = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String firstId = lastStaffId;
        String second = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String id = paidConsultation(paidPatient("Halima Musa", "0803 100 0008"), null);

        send(get(API + "/consultations?view=queue&doctorId=none"), second, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(id)));
        send(post(API + "/consultations/" + id + "/start"), first, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctorId").value(firstId));
        send(post(API + "/consultations/" + id + "/start"), second, null).andExpect(status().isNotFound());
        // Admins see everything, and are told who got there first.
        String adminDoctor = admin;
        send(post(API + "/consultations/" + id + "/start"), adminDoctor, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.endsWith("has already started this consultation.")));
    }

    @Test
    void theWizardSavesDraftsAndCompletingClearsThem() throws Exception {
        String doctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String patientId = paidPatient("Ifeoma Nwosu", "0803 100 0009");
        String id = paidConsultation(patientId, null);

        sendRaw(patch(API + "/consultations/" + id), doctor, "{\"complaint\":\"Fever\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Start the consultation first."));
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());

        Map<String, Object> save = new HashMap<>();
        save.put("vitals", Map.of("bp", "120/80", "temp", 37.9));
        save.put("complaint", "Fever and headache");
        save.put("draft", Map.of("rx", List.of(Map.of("drugId", "DR-00012", "qty", 21, "dose", "500 mg",
                "freq", "Three times daily", "duration", "7 days")), "tests", List.of("mp"), "labNote", "Rule out",
                "step", 4));
        send(patch(API + "/consultations/" + id), doctor, save).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vitals.bp").value("120/80"))
                .andExpect(jsonPath("$.data.draft.step").value(4))
                .andExpect(jsonPath("$.data.draft.savedAt").exists());
        // The draft is the working doctor's alone.
        send(get(API + "/consultations/" + id), admin, null)
                .andExpect(jsonPath("$.data.complaint").value("Fever and headache"))
                .andExpect(jsonPath("$.data.draft").doesNotExist());

        complete(doctor, id, Map.of("notes", Map.of("exam", "Warm")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.diagnosis").value("Add a diagnosis or assessment before finishing."));
        complete(doctor, id, Map.of("notes", Map.of("diagnosis", "Malaria"),
                        "prescription", List.of(Map.of("dose", "1 tab"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data['prescription[0].drugId']").value("Choose a drug for every prescription line."))
                .andExpect(jsonPath("$.data['prescription[0].qty']").value("Enter a quantity of at least 1."));
        complete(doctor, id, Map.of("notes", Map.of("diagnosis", "Malaria"), "tests", List.of("mp", "nope")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data['tests[1]']").value("Choose a test from the price list."));

        complete(doctor, id, Map.of("notes", Map.of("diagnosis", "Uncomplicated malaria")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consultation.status").value("Completed"))
                .andExpect(jsonPath("$.data.consultation.outcome", hasSize(0)))
                .andExpect(jsonPath("$.data.consultation.complaint").value("Fever and headache"))
                .andExpect(jsonPath("$.data.consultation.draft").doesNotExist())
                .andExpect(jsonPath("$.data.consultation.can.amend").value(true));
        complete(doctor, id, Map.of("notes", Map.of("diagnosis", "Again")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This consultation is already completed."));

        send(get(API + "/consultations?view=completed-today"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].diagnosis").value("Uncomplicated malaria"));
        send(get(API + "/patients/" + patientId + "/history"), admin, null)
                .andExpect(jsonPath("$.data[*].kind", hasItem("consultation")));
        send(get(API + "/patients/" + patientId + "/consultations"), admin, null)
                .andExpect(jsonPath("$.data.content[0].id").value(id));
        send(get(API + "/patients/" + patientId), admin, null)
                .andExpect(jsonPath("$.data.patient.lastVisitAt").exists());
        assertThat(actions(patientId)).contains("Consultation saved", "Consultation completed");
    }

    @Test
    void completedNotesChangeOnlyThroughSignedAmendments() throws Exception {
        String doctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String other = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        String patientId = paidPatient("Jide Coker", "0803 100 0010");
        String id = paidConsultation(patientId, null);
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        complete(doctor, id, Map.of("notes", Map.of("diagnosis", "Malaria", "complaint", "Fever")))
                .andExpect(status().isOk());

        // Same complaint, new diagnosis: one change recorded.
        send(patch(API + "/consultations/" + id), doctor,
                        Map.of("complaint", "Fever", "diagnosis", "Severe malaria"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diagnosis").value("Severe malaria"))
                .andExpect(jsonPath("$.data.amendments", hasSize(1)))
                .andExpect(jsonPath("$.data.amendments[0].changes", hasSize(1)))
                .andExpect(jsonPath("$.data.amendments[0].changes[0].field").value("Diagnosis"))
                .andExpect(jsonPath("$.data.amendments[0].changes[0].from").value("Malaria"))
                .andExpect(jsonPath("$.data.amendments[0].by.name").exists());
        send(patch(API + "/consultations/" + id), doctor, Map.of("draft", Map.of("step", 1)))
                .andExpect(status().isBadRequest());
        // A completed visit with someone else is out of another doctor's sight.
        send(patch(API + "/consultations/" + id), other, Map.of("diagnosis", "Typhoid"))
                .andExpect(status().isNotFound());
        // The Global Admin sees all and may amend.
        send(patch(API + "/consultations/" + id), admin, Map.of("followUp", "Review in 3 days"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amendments", hasSize(2)));
        assertThat(actions(patientId)).contains("Consultation amended");
    }

    /* ---------- Helpers ---------- */

    private ResultActions book(String token, String patientId, String typeId, String doctorId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("patientId", patientId, "typeId", typeId));
        if (doctorId != null) body.put("doctorId", doctorId);
        return send(post(API + "/consultations"), token, body);
    }

    /** A General consultation booked and paid in cash, so it is Waiting. */
    private String paidConsultation(String patientId, String doctorId) throws Exception {
        JsonNode booked = data(book(admin, patientId, "general", doctorId).andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        return booked.get("consultation").get("id").asString();
    }

    private ResultActions complete(String token, String id, Map<String, Object> body) throws Exception {
        return send(post(API + "/consultations/" + id + "/complete"), token, body);
    }
}
