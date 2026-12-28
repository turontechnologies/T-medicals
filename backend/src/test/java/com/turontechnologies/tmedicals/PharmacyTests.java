package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Pharmacy (contract §7): the drug list and stock, and prescriptions from paying to dispensing. */
class PharmacyTests extends HospitalApiTestBase {

    private static final Map<Module, Integer> DOCTOR =
            Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1, Module.PHARMACY, 0);
    private static final String FAR = LocalDate.now().plusYears(2).toString();

    private String doctor;
    private String doctorId;
    private String pharmacist;
    private String amoxicillin;
    private String paracetamol;

    @BeforeEach
    void pharmacy() throws Exception {
        doctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        doctorId = lastStaffId;
        pharmacist = staffToken(Map.of(Module.PHARMACY, 2, Module.PATIENTS, 1));
        amoxicillin = drug("Amoxicillin 500 mg", "Antibiotics", 200, 100, 10, FAR);
        paracetamol = drug("Paracetamol 500 mg", "Analgesics", 50, 200, 20, FAR);
    }

    /* ---------- Drugs and stock ---------- */

    @Test
    void drugsAreValidatedAndNamesAreUnique() throws Exception {
        sendRaw(post(API + "/pharmacy/drugs"), admin, "{\"name\":\" \",\"category\":\"A\",\"unit\":\"tab\",\"price\":0,\"reorder\":-1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.name").value("Enter the drug name."))
                .andExpect(jsonPath("$.data.price").value("Enter a price of at least 1."))
                .andExpect(jsonPath("$.data.reorder").value("Reorder level can’t be negative."))
                .andExpect(jsonPath("$.data.expiry").value("Enter the expiry date."));
        send(post(API + "/pharmacy/drugs"), admin, drugBody("amoxicillin 500 MG", "Antibiotics", 100, 5, 1, FAR))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A drug called amoxicillin 500 MG already exists."));
        // Managing drugs needs pharmacy 3.
        send(post(API + "/pharmacy/drugs"), pharmacist, drugBody("Ibuprofen", "Analgesics", 80, 5, 1, FAR))
                .andExpect(status().isForbidden());

        // Editing changes everything but the stock.
        Map<String, Object> edit = drugBody("Amoxicillin 500 mg", "Antibiotics", 250, 999, 15, FAR);
        send(put(API + "/pharmacy/drugs/" + amoxicillin), admin, edit).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.price").value(250))
                .andExpect(jsonPath("$.data.qty").value(100))
                .andExpect(jsonPath("$.data.reorder").value(15));
    }

    @Test
    void stockStatusFollowsTheFirstMatchingRule() throws Exception {
        String soon = LocalDate.now().plusDays(30).toString();
        String past = LocalDate.now().minusDays(1).toString();
        String low = drug("Low Drug", "Other", 10, 5, 10, FAR);
        String out = drug("Out Drug", "Other", 10, 0, 10, FAR);
        String expiring = drug("Expiring Drug", "Other", 10, 50, 10, soon);
        String expired = drug("Expired Drug", "Other", 10, 50, 10, past);

        send(get(API + "/pharmacy/drugs/" + low), admin, null).andExpect(jsonPath("$.data.stockStatus").value("Low stock"));
        send(get(API + "/pharmacy/drugs/" + out), admin, null).andExpect(jsonPath("$.data.stockStatus").value("Out of stock"));
        send(get(API + "/pharmacy/drugs/" + expiring), admin, null)
                .andExpect(jsonPath("$.data.stockStatus").value("Expiring soon"));
        send(get(API + "/pharmacy/drugs/" + expired), admin, null).andExpect(jsonPath("$.data.stockStatus").value("Expired"));
        send(get(API + "/pharmacy/drugs/" + amoxicillin), admin, null)
                .andExpect(jsonPath("$.data.stockStatus").value("In stock"));

        send(get(API + "/pharmacy/drugs?stock=Low stock"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(low)))
                .andExpect(jsonPath("$.data.content", hasSize(1)));
        send(get(API + "/pharmacy/drugs?stock=In stock"), admin, null)
                .andExpect(jsonPath("$.data.content", hasSize(2)));
        send(get(API + "/pharmacy/drugs/summary"), admin, null)
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.lowStock").value(1))
                .andExpect(jsonPath("$.data.outOfStock").value(1))
                .andExpect(jsonPath("$.data.expiringSoon").value(1))
                .andExpect(jsonPath("$.data.expired").value(1))
                // 200 × 100 + 50 × 200 + 10 × 5 + 10 × 50: the out-of-stock drug adds nothing, the expired one is left out.
                .andExpect(jsonPath("$.data.stockValue").value(30550))
                .andExpect(jsonPath("$.data.categories", hasItem("Antibiotics")));
        // The doctor's picker leaves out what can't be given.
        send(get(API + "/pharmacy/drugs?inStock=true&size=100"), doctor, null)
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(out))))
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(expired))))
                .andExpect(jsonPath("$.data.content[*].id", hasItem(low)));
        String frontDesk = staffToken(Map.of(Module.PATIENTS, 2, Module.CONSULTATION, 1));
        send(get(API + "/pharmacy/drugs"), frontDesk, null).andExpect(status().isForbidden());
    }

    @Test
    void restockingAddsStockAndIsAudited() throws Exception {
        String newExpiry = LocalDate.now().plusYears(3).toString();
        send(post(API + "/pharmacy/drugs/" + amoxicillin + "/restock"), admin,
                        Map.of("qty", 200, "expiry", newExpiry, "batch", "AMX-2412-B"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.qty").value(300))
                .andExpect(jsonPath("$.data.expiry").value(newExpiry));
        send(post(API + "/pharmacy/drugs/" + amoxicillin + "/restock"), admin, Map.of("qty", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.qty").value("Enter a quantity of at least 1."));
        assertThat(audit.findByEntityAndEntityIdOrderByAtDesc("Drug", amoxicillin))
                .anyMatch(e -> "Stock received".equals(e.getAction()));
    }

    /* ---------- From the consultation to the pharmacy ---------- */

    @Test
    void completingWithAPrescriptionRaisesTheTaskAndItsBill() throws Exception {
        String patientId = clearPatient("Amaka Obi", "0803 200 0001");
        JsonNode done = prescribe(patientId, List.of(rx(paracetamol, 10), rx(amoxicillin, 21)));
        JsonNode task = done.get("pharmacyTask");
        String taskId = task.get("id").asString();

        assertThat(taskId).startsWith("RX-");
        assertThat(done.get("consultation").get("outcome").get(0).asString()).isEqualTo("Pharmacy");
        assertThat(done.get("consultation").get("pharmacyTaskId").asString()).isEqualTo(taskId);
        assertThat(task.get("status").asString()).isEqualTo("Pending");
        assertThat(task.get("doctor").get("id").asString()).isEqualTo(doctorId);
        assertThat(task.get("items").get(1).get("billQty").asInt()).isEqualTo(21);
        assertThat(task.get("items").get(1).get("stock").asInt()).isEqualTo(100);
        assertThat(task.get("bill").get("total").asLong()).isEqualTo(10 * 50 + 21 * 200);

        String billId = task.get("billId").asString();
        send(get(API + "/bills/" + billId), admin, null)
                .andExpect(jsonPath("$.data.service").value("Pharmacy"))
                .andExpect(jsonPath("$.data.lines[1].desc").value("Amoxicillin 500 mg × 21"))
                .andExpect(jsonPath("$.data.lines[1].drugId").value(amoxicillin));
        send(get(API + "/pharmacy/tasks/counts"), pharmacist, null)
                .andExpect(jsonPath("$.data.pending").value(1))
                .andExpect(jsonPath("$.data.ready").value(0));

        pay(admin, billId, 4700, "Cash", null).andExpect(status().isOk());
        send(get(API + "/pharmacy/tasks?view=ready"), pharmacist, null)
                .andExpect(jsonPath("$.data.content[0].id").value(taskId))
                .andExpect(jsonPath("$.data.content[0].status").value("Processing"))
                .andExpect(jsonPath("$.data.content[0].drugs[1]").value("Amoxicillin 500 mg"))
                .andExpect(jsonPath("$.data.content[0].billStatus").value("Fully Paid"));
        send(get(API + "/pharmacy/tasks?q=amoxi"), pharmacist, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(taskId)));
        // The prescribing doctor can open it; the profile lists it; the timeline shows it.
        send(get(API + "/pharmacy/tasks/" + taskId), doctor, null).andExpect(status().isOk());
        send(get(API + "/patients/" + patientId + "/prescriptions"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].id").value(taskId));
        send(get(API + "/patients/" + patientId + "/history"), admin, null)
                .andExpect(jsonPath("$.data[*].kind", hasItem("prescription")));
    }

    @Test
    void prescriptionsAreCheckedAgainstTheDrugListAndAllergies() throws Exception {
        String patientId = paidPatient("Bola Ade", "0803 200 0002"); // allergic to Penicillin (the shared test patient)
        String id = startedConsultation(patientId);
        complete(id, List.of(rx("DR-99999", 5)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data['prescription[0].drugId']").value("Choose a drug for every prescription line."));
        complete(id, List.of(rx(paracetamol, 5), rx(amoxicillin, 5)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Amoxicillin 500 mg clashes with the patient’s allergy to Penicillin."));
        // Nothing was half-done: the consultation is still open.
        send(get(API + "/consultations/" + id), doctor, null).andExpect(jsonPath("$.data.status").value("In progress"));
    }

    @Test
    void dispensingNeedsFullPaymentAndReducesStock() throws Exception {
        String patientId = clearPatient("Chika Eze", "0803 200 0003");
        JsonNode task = prescribe(patientId, List.of(rx(paracetamol, 30))).get("pharmacyTask");
        String taskId = task.get("id").asString();
        String billId = task.get("billId").asString();

        pay(admin, billId, 1000, "Cash", null).andExpect(status().isOk()); // part of ₦1,500
        dispense(taskId, Map.of("0", 10)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Drugs can only be dispensed after the bill is fully paid."));
        pay(admin, billId, 500, "Cash", null).andExpect(status().isOk());

        dispense(taskId, Map.of("0", 0)).andExpect(status().isBadRequest());
        dispense(taskId, Map.of("0", 31)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Only 30 of Paracetamol 500 mg left to dispense."));
        dispense(taskId, Map.of("0", 10)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Partially Fulfilled"))
                .andExpect(jsonPath("$.data.items[0].dispensed").value(10))
                .andExpect(jsonPath("$.data.items[0].stock").value(190))
                .andExpect(jsonPath("$.data.dispensings[0].lines[0].qty").value(10));
        dispense(taskId, Map.of("0", 20)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Completed"))
                .andExpect(jsonPath("$.data.completedAt").exists())
                .andExpect(jsonPath("$.data.can.dispense").value(false));
        dispense(taskId, Map.of("0", 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This prescription is already completed."));
        send(get(API + "/pharmacy/drugs/" + paracetamol), admin, null).andExpect(jsonPath("$.data.qty").value(170));
        send(get(API + "/pharmacy/tasks/counts"), pharmacist, null).andExpect(jsonPath("$.data.completedToday").value(1));
        assertThat(actions(patientId)).contains("Drugs dispensed");
    }

    @Test
    void stockLimitsWhatCanBeDispensed() throws Exception {
        String scarce = drug("Scarce Syrup", "Other", 100, 4, 2, FAR);
        String patientId = clearPatient("Dayo Ola", "0803 200 0004");
        JsonNode task = prescribe(patientId, List.of(rx(scarce, 6))).get("pharmacyTask");
        pay(admin, task.get("billId").asString(), 600, "Cash", null).andExpect(status().isOk());
        dispense(task.get("id").asString(), Map.of("0", 5)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Only 4 bottle of Scarce Syrup in stock."));
    }

    @Test
    void billingFewerThanPrescribedReducesTheBill() throws Exception {
        String patientId = clearPatient("Efe Udo", "0803 200 0005");
        JsonNode task = prescribe(patientId, List.of(rx(amoxicillin, 21))).get("pharmacyTask");
        String taskId = task.get("id").asString();
        String billId = task.get("billId").asString();

        billQty(taskId, 14, "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reason").value("Give a reason for the change."));
        billQty(taskId, 22, "More").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can’t bill more than was prescribed."));

        pay(admin, billId, 2800, "Cash", null).andExpect(status().isOk()); // ₦2,800 of ₦4,200
        billQty(taskId, 13, "Has some").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This would put the bill below what’s been paid. Request a refund instead."));
        // 14 × ₦200 is exactly what's paid, so the bill is now fully paid and the task is ready.
        billQty(taskId, 14, "Patient already has 7 at home").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].qty").value(21))
                .andExpect(jsonPath("$.data.items[0].billQty").value(14))
                .andExpect(jsonPath("$.data.bill.total").value(2800))
                .andExpect(jsonPath("$.data.status").value("Processing"));
        send(get(API + "/bills/" + billId), admin, null)
                .andExpect(jsonPath("$.data.adjustments[0].reason").value("Patient already has 7 at home"))
                .andExpect(jsonPath("$.data.lines[0].qty").value(14));
    }

    @Test
    void substitutionsWaitForThePrescribingDoctor() throws Exception {
        String augmentin = drug("Co-amoxiclav 625 mg", "Antibiotics", 300, 50, 5, FAR);
        String patientId = clearPatient("Femi Bello", "0803 200 0006");
        JsonNode task = prescribe(patientId, List.of(rx(paracetamol, 10), rx(amoxicillin, 10))).get("pharmacyTask");
        String taskId = task.get("id").asString();
        String billId = task.get("billId").asString();

        substitute(taskId, 1, amoxicillin, "Out").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.drugId").value("Choose a different drug."));
        substitute(taskId, 1, augmentin, "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reason").value("Give a reason."));
        substitute(taskId, 1, augmentin, "Amoxicillin out of stock").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Awaiting doctor"))
                .andExpect(jsonPath("$.data.items[1].sub.status").value("Pending"));
        substitute(taskId, 1, augmentin, "Again").andExpect(status().isConflict());
        send(get(API + "/pharmacy/tasks/counts"), pharmacist, null).andExpect(jsonPath("$.data.awaitingDoctor").value(1));

        // Another doctor can't answer, and doesn't even see it.
        String other = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        decide(other, taskId, 1, true).andExpect(status().isNotFound());
        send(get(API + "/pharmacy/tasks/" + taskId), doctor, null).andExpect(jsonPath("$.data.can.decide").value(true));
        decide(doctor, taskId, 1, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Pending"))
                .andExpect(jsonPath("$.data.items[1].drugId").value(augmentin))
                .andExpect(jsonPath("$.data.items[1].name").value("Co-amoxiclav 625 mg"))
                .andExpect(jsonPath("$.data.items[1].sub.status").value("Approved"))
                .andExpect(jsonPath("$.data.bill.total").value(10 * 50 + 10 * 300));
        decide(doctor, taskId, 1, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("There’s no substitution waiting on this item."));
        send(get(API + "/bills/" + billId), admin, null)
                .andExpect(jsonPath("$.data.lines[1].desc").value("Co-amoxiclav 625 mg × 10"));

        // Once anything is paid, swapping is off.
        pay(admin, billId, 100, "Cash", null).andExpect(status().isOk());
        substitute(taskId, 0, augmentin, "Out").andExpect(status().isConflict());
        assertThat(actions(patientId)).contains("Substitution proposed", "Substitution approved");
    }

    @Test
    void cancellingAnUnpaidPrescriptionCancelsItsBill() throws Exception {
        String patientId = clearPatient("Gbenga Ali", "0803 200 0007");
        JsonNode task = prescribe(patientId, List.of(rx(paracetamol, 10))).get("pharmacyTask");
        String taskId = task.get("id").asString();

        cancelTask(taskId, "").andExpect(status().isBadRequest());
        cancelTask(taskId, "Patient declined").andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Prescription cancelled."))
                .andExpect(jsonPath("$.data.status").value("Cancelled"))
                .andExpect(jsonPath("$.data.cancelled.reason").value("Patient declined"));
        send(get(API + "/bills/" + task.get("billId").asString()), admin, null)
                .andExpect(jsonPath("$.data.totals.status").value("Cancelled"));
        cancelTask(taskId, "Again").andExpect(status().isConflict());
    }

    @Test
    void cancellingAPaidPrescriptionAsksFinanceForARefund() throws Exception {
        String patientId = clearPatient("Halima Musa", "0803 200 0008");
        JsonNode task = prescribe(patientId, List.of(rx(amoxicillin, 21))).get("pharmacyTask");
        String taskId = task.get("id").asString();
        String billId = task.get("billId").asString();
        pay(admin, billId, 4200, "Cash", null).andExpect(status().isOk());

        cancelTask(taskId, "Patient declined").andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Cancelled. A refund of ₦4,200 is waiting for finance approval."));
        send(get(API + "/bills/" + billId), admin, null)
                .andExpect(jsonPath("$.data.refund.status").value("Requested"))
                .andExpect(jsonPath("$.data.refund.amount").value(4200));
    }

    @Test
    void nothingCanBeCancelledOnceDispensedAndFinanceCancellingTheBillCancelsTheTask() throws Exception {
        String patientId = clearPatient("Ifeoma Nwosu", "0803 200 0009");
        JsonNode first = prescribe(patientId, List.of(rx(paracetamol, 10))).get("pharmacyTask");
        pay(admin, first.get("billId").asString(), 500, "Cash", null).andExpect(status().isOk());
        dispense(first.get("id").asString(), Map.of("0", 5)).andExpect(status().isOk());
        cancelTask(first.get("id").asString(), "Changed mind").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Some drugs were already dispensed."));

        JsonNode second = prescribe(patientId, List.of(rx(paracetamol, 4))).get("pharmacyTask");
        cancel(admin, second.get("billId").asString()).andExpect(status().isOk());
        send(get(API + "/pharmacy/tasks/" + second.get("id").asString()), pharmacist, null)
                .andExpect(jsonPath("$.data.status").value("Cancelled"));
    }

    /* ---------- Helpers ---------- */

    private Map<String, Object> drugBody(String name, String category, long price, int qty, int reorder, String expiry) {
        Map<String, Object> d = new HashMap<>();
        d.put("name", name);
        d.put("category", category);
        d.put("unit", name.contains("Syrup") ? "bottle" : "tablet");
        d.put("price", price);
        d.put("qty", qty);
        d.put("reorder", reorder);
        d.put("expiry", expiry);
        return d;
    }

    private String drug(String name, String category, long price, int qty, int reorder, String expiry) throws Exception {
        return data(send(post(API + "/pharmacy/drugs"), admin, drugBody(name, category, price, qty, reorder, expiry))
                        .andExpect(status().isCreated()))
                .get("id").asString();
    }

    private static Map<String, Object> rx(String drugId, int qty) {
        return Map.of("drugId", drugId, "qty", qty, "dose", "1 tab", "freq", "Twice daily", "duration", "5 days");
    }

    /** A paid-up patient with no known allergies, so any drug can be prescribed. */
    private String clearPatient(String name, String phone) throws Exception {
        Map<String, Object> body = patient(name, phone);
        body.put("allergies", List.of());
        JsonNode created = data(register(admin, body).andExpect(status().isCreated()));
        pay(admin, created.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        return created.get("patient").get("id").asString();
    }

    /** A paid General consultation, started by the doctor. */
    private String startedConsultation(String patientId) throws Exception {
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        String id = booked.get("consultation").get("id").asString();
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        return id;
    }

    private ResultActions complete(String consultationId, List<Map<String, Object>> prescription) throws Exception {
        return send(post(API + "/consultations/" + consultationId + "/complete"), doctor,
                Map.of("notes", Map.of("diagnosis", "Malaria"), "prescription", prescription));
    }

    /** Book, pay, start and complete a consultation with this prescription. */
    private JsonNode prescribe(String patientId, List<Map<String, Object>> prescription) throws Exception {
        return data(complete(startedConsultation(patientId), prescription).andExpect(status().isOk()));
    }

    private ResultActions dispense(String taskId, Map<String, Integer> quantities) throws Exception {
        return send(post(API + "/pharmacy/tasks/" + taskId + "/dispense"), pharmacist, Map.of("quantities", quantities));
    }

    private ResultActions billQty(String taskId, int qty, String reason) throws Exception {
        return send(put(API + "/pharmacy/tasks/" + taskId + "/items/0/bill-quantity"), pharmacist,
                Map.of("billQty", qty, "reason", reason));
    }

    private ResultActions substitute(String taskId, int index, String drugId, String reason) throws Exception {
        return send(post(API + "/pharmacy/tasks/" + taskId + "/items/" + index + "/substitution"), pharmacist,
                Map.of("drugId", drugId, "reason", reason));
    }

    private ResultActions decide(String token, String taskId, int index, boolean approve) throws Exception {
        return send(post(API + "/pharmacy/tasks/" + taskId + "/items/" + index + "/substitution/decision"), token,
                Map.of("approve", approve));
    }

    private ResultActions cancelTask(String taskId, String reason) throws Exception {
        return send(post(API + "/pharmacy/tasks/" + taskId + "/cancel"), pharmacist, Map.of("reason", reason));
    }
}
