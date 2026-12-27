package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Laboratory (contract §8): lab requests from completed consultations, from paying to results. */
class LabTests extends HospitalApiTestBase {

    private static final Map<Module, Integer> DOCTOR = Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1);
    /** A 1×1 PNG. */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private String doctor;
    private String doctorId;
    private String scientist;

    @BeforeEach
    void lab() throws Exception {
        doctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        doctorId = lastStaffId;
        scientist = staffToken(Map.of(Module.LABORATORY, 2, Module.PATIENTS, 1));
    }

    @Test
    void completingWithTestsRaisesTheRequestAndItsBill() throws Exception {
        String patientId = paidPatient("Amaka Obi", "0803 300 0001");
        JsonNode done = order(patientId, List.of("mp", "fbc"));
        JsonNode task = done.get("labTask");
        String taskId = task.get("id").asString();

        assertThat(taskId).startsWith("LB-");
        assertThat(done.get("pharmacyTask").isNull()).isTrue();
        assertThat(done.get("consultation").get("outcome").get(0).asString()).isEqualTo("Laboratory");
        assertThat(done.get("consultation").get("labTaskId").asString()).isEqualTo(taskId);
        assertThat(task.get("status").asString()).isEqualTo("Pending");
        assertThat(task.get("readyToStart").asBoolean()).isFalse();
        assertThat(task.get("paidAt").isNull()).isTrue();
        assertThat(task.get("clinicalNote").asString()).isEqualTo("Rule out malaria");
        assertThat(task.get("tests").get(0).get("name").asString()).isEqualTo("Malaria Parasite");
        assertThat(task.get("tests").get(0).get("range").asString()).isEqualTo("Not seen");
        assertThat(task.get("tests").get(1).get("price").asLong()).isEqualTo(4500);
        assertThat(task.get("bill").get("total").asLong()).isEqualTo(6500);

        send(get(API + "/bills/" + task.get("billId").asString()), admin, null)
                .andExpect(jsonPath("$.data.service").value("Laboratory"))
                .andExpect(jsonPath("$.data.lines[0].desc").value("Malaria Parasite"))
                .andExpect(jsonPath("$.data.lines[1].testId").value("fbc"));
        send(get(API + "/lab/tasks?q=malaria"), scientist, null)
                .andExpect(jsonPath("$.data.content[0].id").value(taskId))
                .andExpect(jsonPath("$.data.content[0].tests[1]").value("Full Blood Count"))
                .andExpect(jsonPath("$.data.content[0].billStatus").value("Unpaid"));
        send(get(API + "/lab/tasks/counts"), scientist, null)
                .andExpect(jsonPath("$.data.pending").value(1))
                .andExpect(jsonPath("$.data.readyToStart").value(0));
        send(get(API + "/patients/" + patientId + "/history"), admin, null)
                .andExpect(jsonPath("$.data[*].kind", hasItem("lab-request")));
    }

    @Test
    void startingNeedsAFullyPaidBillAndPaidRequestsComeFirst() throws Exception {
        JsonNode older = order(paidPatient("Bola Ade", "0803 300 0002"), List.of("mp")).get("labTask");
        JsonNode newer = order(paidPatient("Chika Eze", "0803 300 0003"), List.of("fbs")).get("labTask");
        String id = newer.get("id").asString();

        start(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Investigations can’t start until the bill is fully paid."));
        pay(admin, newer.get("billId").asString(), 1500, "Cash", null).andExpect(status().isOk());

        send(get(API + "/lab/tasks?view=pending"), scientist, null)
                .andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].readyToStart").value(true))
                .andExpect(jsonPath("$.data.content[1].id").value(older.get("id").asString()));
        send(get(API + "/lab/tasks/counts"), scientist, null).andExpect(jsonPath("$.data.readyToStart").value(1));

        // Level 1 can look but not work.
        String viewer = staffToken(Map.of(Module.LABORATORY, 1));
        send(get(API + "/lab/tasks/" + id), viewer, null).andExpect(jsonPath("$.data.can.start").value(false));
        send(post(API + "/lab/tasks/" + id + "/start"), viewer, null).andExpect(status().isForbidden());

        start(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Processing"))
                .andExpect(jsonPath("$.data.startedBy.id").exists())
                .andExpect(jsonPath("$.data.can.enterResults").value(true));
        start(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This request is already being processed."));
        send(get(API + "/lab/tasks?view=processing"), scientist, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(id)));
    }

    @Test
    void resultsAreRecordedCorrectedWithAReasonAndSentToTheDoctor() throws Exception {
        String patientId = paidPatient("Dayo Ola", "0803 300 0004");
        String id = paidTask(patientId, List.of("mp", "fbc"));

        result(id, 0, Map.of("value", "Seen (++)", "flag", "Abnormal")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Start processing first."));
        start(id).andExpect(status().isOk());

        result(id, 0, Map.of("value", " ", "flag", "Bad")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.value").value("Enter a result."))
                .andExpect(jsonPath("$.data.flag").value("Choose Normal, High, Low, Abnormal or Critical."));
        result(id, 0, Map.of("value", "Seen (+)", "flag", "Abnormal", "comment", "Repeat in 48h"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tests[0].status").value("Done"))
                .andExpect(jsonPath("$.data.tests[0].result.value").value("Seen (+)"))
                .andExpect(jsonPath("$.data.tests[0].result.by.id").exists());
        result(id, 0, Map.of("value", "Seen (++)", "flag", "Abnormal")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reason").value("Give a reason for changing a recorded result."));
        result(id, 0, Map.of("value", "Seen (++)", "flag", "Critical", "reason", "Wrong sample keyed in"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tests[0].result.value").value("Seen (++)"))
                .andExpect(jsonPath("$.data.tests[0].previous", hasSize(1)))
                .andExpect(jsonPath("$.data.tests[0].previous[0].value").value("Seen (+)"))
                .andExpect(jsonPath("$.data.tests[0].previous[0].reason").value("Wrong sample keyed in"))
                .andExpect(jsonPath("$.data.tests[0].previous[0].replacedBy.id").exists());

        complete(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Record a result for every test, or cancel the ones you can’t do."));
        result(id, 1, Map.of("value", "Normal panel", "flag", "Normal")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.can.complete").value(true));
        complete(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Completed"))
                .andExpect(jsonPath("$.data.completedBy.id").exists());
        complete(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This lab request is already completed."));

        // The doctor sees it in the callout, the profile and the timeline.
        send(get(API + "/consultations/counts"), doctor, null)
                .andExpect(jsonPath("$.data.resultsReady[0].labTaskId").value(id))
                .andExpect(jsonPath("$.data.resultsReady[0].patient.name").value("Dayo Ola"));
        send(get(API + "/patients/" + patientId + "/lab-tasks"), doctor, null)
                .andExpect(jsonPath("$.data.content[0].results[0].value").value("Seen (++)"))
                .andExpect(jsonPath("$.data.content[0].results[0].flag").value("Critical"));
        send(get(API + "/patients/" + patientId + "/history"), doctor, null)
                .andExpect(jsonPath("$.data[*].kind", hasItem("lab-result")));
        send(get(API + "/lab/tasks?view=completed-today"), scientist, null)
                .andExpect(jsonPath("$.data.content[0].id").value(id));
        assertThat(audit.findByEntityAndEntityIdOrderByAtDesc("Lab request", id))
                .extracting(e -> e.getAction())
                .contains("Lab result recorded", "Lab result corrected", "Lab request completed");
    }

    @Test
    void resultFilesAreKeptAndOpenedThroughSignedLinks() throws Exception {
        String id = paidTask(paidPatient("Efe Udo", "0803 300 0005"), List.of("mp"));
        start(id).andExpect(status().isOk());

        result(id, 0, withFile("data:text/plain;base64,aGVsbG8=")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.file").value("Use an image or a PDF."));
        String big = "data:image/png;base64," + Base64.getEncoder().encodeToString(new byte[5 * 1024 * 1024 + 10]);
        result(id, 0, withFile(big)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.file").value("Use a file under 5 MB."));

        JsonNode saved = data(result(id, 0, withFile("data:image/png;base64," + Base64.getEncoder().encodeToString(PNG)))
                .andExpect(status().isOk()));
        JsonNode file = saved.get("tests").get(0).get("result").get("file");
        assertThat(file.get("id").asString()).startsWith("LF-");
        assertThat(file.get("name").asString()).isEqualTo("slide.png");
        assertThat(file.get("size").asLong()).isEqualTo(PNG.length);
        String url = file.get("url").asString();

        // No token needed: the signed link is the permission.
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(content().bytes(PNG));
        mvc.perform(get(url.replaceAll("signature=[^&]+", "signature=forged"))).andExpect(status().isForbidden());
        mvc.perform(get(url.replaceAll("expires=\\d+", "expires=1"))).andExpect(status().isForbidden());

        // A correction can keep the same file by sending its id.
        Map<String, Object> keep = new HashMap<>(Map.of("value", "Not seen", "flag", "Normal", "reason", "Re-read"));
        keep.put("file", Map.of("id", file.get("id").asString()));
        result(id, 0, keep).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tests[0].result.file.id").value(file.get("id").asString()))
                .andExpect(jsonPath("$.data.tests[0].previous[0].file.id").value(file.get("id").asString()));
        // Without a file, the new result has none.
        result(id, 0, Map.of("value", "Not seen", "flag", "Normal", "reason", "No slide")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tests[0].result.file").isEmpty());
    }

    @Test
    void aPaidTestThatCantBeDoneIsRefundedThroughFinance() throws Exception {
        String id = paidTask(paidPatient("Funke Ojo", "0803 300 0006"), List.of("mp", "fbc"));
        start(id).andExpect(status().isOk());
        result(id, 1, Map.of("value", "Normal panel", "flag", "Normal")).andExpect(status().isOk());

        cancelTest(id, 1, Map.of("reason", "Too late")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This test already has a result."));
        cancelTest(id, 0, Map.of("reason", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reason").value("Give a reason."));
        cancelTest(id, 0, Map.of("reason", "Reagent out of stock", "resolution", "cash")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.resolution").value("Choose refund or credit."));

        JsonNode task = data(cancelTest(id, 0, Map.of("reason", "Reagent out of stock", "resolution", "refund"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Test cancelled. A refund of ₦2,000 is waiting for finance approval."))
                .andExpect(jsonPath("$.data.tests[0].status").value("Cancelled"))
                .andExpect(jsonPath("$.data.tests[0].cancelled.resolution").value("refund"))
                .andExpect(jsonPath("$.data.status").value("Processing")));
        send(get(API + "/bills/" + task.get("billId").asString()), admin, null)
                .andExpect(jsonPath("$.data.totals.total").value(4500))
                .andExpect(jsonPath("$.data.lines[0].amount").value(0))
                .andExpect(jsonPath("$.data.refund.amount").value(2000))
                .andExpect(jsonPath("$.data.refund.status").value("Requested"))
                .andExpect(jsonPath("$.data.adjustments[0].reason").value("Malaria Parasite cancelled: Reagent out of stock"));

        // The cancelled test doesn't hold up completion.
        complete(id).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("Completed"));
    }

    @Test
    void aPaidTestThatCantBeDoneCanBeKeptAsCredit() throws Exception {
        String patientId = paidPatient("Gbenga Ade", "0803 300 0007");
        String id = paidTask(patientId, List.of("mp", "fbc"));

        cancelTest(id, 1, Map.of("reason", "Analyser down", "resolution", "credit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Test cancelled. ₦4,500 was added to the patient’s credit."));
        send(get(API + "/patients/" + patientId), admin, null).andExpect(jsonPath("$.data.patient.credit").value(4500));
        assertThat(audit.findByEntityAndEntityIdOrderByAtDesc("Patient", patientId))
                .extracting(e -> e.getAction())
                .contains("Credit added");
    }

    @Test
    void unpaidTestsThatCantBeDoneShrinkTheBillAndCancelTheRequestWhenNoneAreLeft() throws Exception {
        JsonNode task = order(paidPatient("Halima Bello", "0803 300 0008"), List.of("mp", "fbc")).get("labTask");
        String id = task.get("id").asString();
        String billId = task.get("billId").asString();

        // Part-paid: once FBC is struck out, what was paid covers the rest.
        pay(admin, billId, 2000, "Cash", null).andExpect(status().isOk());
        cancelTest(id, 1, Map.of("reason", "Analyser down")).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Test cancelled."))
                .andExpect(jsonPath("$.data.readyToStart").value(true))
                .andExpect(jsonPath("$.data.bill.status").value("Fully Paid"));

        JsonNode other = order(paidPatient("Ifeoma Nwosu", "0803 300 0009"), List.of("mp", "fbc")).get("labTask");
        String otherId = other.get("id").asString();
        cancelTest(otherId, 0, Map.of("reason", "No reagent")).andExpect(status().isOk());
        cancelTest(otherId, 1, Map.of("reason", "Analyser down")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Cancelled"))
                .andExpect(jsonPath("$.data.cancelledAt").exists());
        send(get(API + "/bills/" + other.get("billId").asString()), admin, null)
                .andExpect(jsonPath("$.data.totals.status").value("Cancelled"));
        start(otherId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This lab request was cancelled."));
        send(get(API + "/lab/tasks?view=history"), scientist, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(otherId)));
    }

    @Test
    void cancellingTheBillCancelsTheRequest() throws Exception {
        JsonNode task = order(paidPatient("Jide Coker", "0803 300 0010"), List.of("ua")).get("labTask");
        cancel(admin, task.get("billId").asString()).andExpect(status().isOk());
        send(get(API + "/lab/tasks/" + task.get("id").asString()), scientist, null)
                .andExpect(jsonPath("$.data.status").value("Cancelled"));
    }

    @Test
    void doctorsSeeOnlyTheirOwnRequests() throws Exception {
        String id = order(paidPatient("Kemi Lawal", "0803 300 0011"), List.of("mp")).get("labTask").get("id").asString();
        send(get(API + "/lab/tasks/" + id), doctor, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.can.start").value(false));
        String otherDoctor = staffToken(DOCTOR, Set.of(Department.CONSULTATION));
        send(get(API + "/lab/tasks/" + id), otherDoctor, null).andExpect(status().isNotFound());
        send(get(API + "/lab/tasks"), doctor, null).andExpect(status().isForbidden());
        send(get(API + "/consultations/counts"), otherDoctor, null)
                .andExpect(jsonPath("$.data.resultsReady[*].labTaskId", not(hasItem(id))));
        send(get(API + "/lab/tasks?view=later"), scientist, null).andExpect(status().isBadRequest());
    }

    /* ---------- Helpers ---------- */

    /** Book, pay, start and complete a consultation that orders these tests. */
    private JsonNode order(String patientId, List<String> tests) throws Exception {
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        String id = booked.get("consultation").get("id").asString();
        send(post(API + "/consultations/" + id + "/start"), doctor, null).andExpect(status().isOk());
        return data(send(post(API + "/consultations/" + id + "/complete"), doctor,
                        Map.of("notes", Map.of("diagnosis", "Fever"), "tests", tests, "labNote", "Rule out malaria"))
                .andExpect(status().isOk()));
    }

    /** A request whose bill is paid in full. */
    private String paidTask(String patientId, List<String> tests) throws Exception {
        JsonNode task = order(patientId, tests).get("labTask");
        pay(admin, task.get("billId").asString(), task.get("bill").get("total").asLong(), "Cash", null)
                .andExpect(status().isOk());
        return task.get("id").asString();
    }

    private static Map<String, Object> withFile(String dataUrl) {
        Map<String, Object> body = new HashMap<>(Map.of("value", "Seen (+)", "flag", "Abnormal"));
        body.put("file", Map.of("name", "slide.png", "dataUrl", dataUrl));
        return body;
    }

    private ResultActions start(String id) throws Exception {
        return send(post(API + "/lab/tasks/" + id + "/start"), scientist, null);
    }

    private ResultActions result(String id, int index, Map<String, Object> body) throws Exception {
        return send(put(API + "/lab/tasks/" + id + "/tests/" + index + "/result"), scientist, body);
    }

    private ResultActions cancelTest(String id, int index, Map<String, Object> body) throws Exception {
        return send(post(API + "/lab/tasks/" + id + "/tests/" + index + "/cancel"), scientist, body);
    }

    private ResultActions complete(String id) throws Exception {
        return send(post(API + "/lab/tasks/" + id + "/complete"), scientist, null);
    }
}
