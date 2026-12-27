package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The read-only patient record for Super Admins (contract §16.4). */
class PlatformPatientRecordTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Test
    void aSuperAdminSeesTheWholeRecordAndEveryOpeningIsLogged() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        String patientId = paidPatient("Ifeoma Eze", "0803 930 0001");
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general"))
                .andExpect(status().isCreated()));
        String consultation = booked.get("consultation").get("id").asString();
        String visitBill = booked.get("bill").get("id").asString();
        pay(admin, visitBill, 5000, "Cash", null).andExpect(status().isOk());
        send(post(API + "/consultations/" + consultation + "/start"), doctor, null).andExpect(status().isOk());
        send(post(API + "/consultations/" + consultation + "/complete"), doctor,
                Map.of("notes", Map.of("diagnosis", "Malaria", "complaint", "Fever"))).andExpect(status().isOk());

        String superAdmin = superWith(Map.of(PlatformArea.PATIENTS, 1, PlatformArea.HOSPITALS, 1));
        String base = API + "/platform/patients/" + patientId;

        JsonNode r = data(send(get(base), superAdmin, null).andExpect(status().isOk()));
        assertThat(r.get("patient").get("name").asString()).isEqualTo("Ifeoma Eze");
        assertThat(r.get("patient").get("allergies").get(0).asString()).isEqualTo("Penicillin");
        assertThat(r.get("hospital").get("id").asString()).isEqualTo(hospitalId);
        assertThat(r.get("hospital").get("code").asString()).isEqualTo(code);
        assertThat(r.get("hospital").get("name").asString()).isEqualTo("Hospital " + code);
        List<String> kinds = new ArrayList<>();
        r.get("history").forEach(e -> kinds.add(e.get("kind").asString()));
        assertThat(kinds).contains("registration", "consultation");
        JsonNode visit = r.get("consultations").get(0);
        assertThat(visit.get("id").asString()).isEqualTo(consultation);
        assertThat(visit.get("diagnosis").asString()).isEqualTo("Malaria");
        assertThat(visit.get("can").get("start").asBoolean()).isFalse();
        assertThat(visit.get("can").get("pay").asBoolean()).isFalse();
        assertThat(r.get("bills")).hasSize(2);
        assertThat(r.get("bills").get(0).get("id").asString()).isEqualTo(visitBill);
        assertThat(r.get("bills").get(1).get("service").asString()).isEqualTo("Registration");

        // The opening is in the hospital's audit log, on the patient's activity.
        send(get(API + "/patients/" + patientId + "/activity"), admin, null)
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Viewed patient record (Super Admin)")));

        JsonNode full = data(send(get(base + "/consultations/" + consultation), superAdmin, null)
                .andExpect(status().isOk()));
        assertThat(full.get("complaint").asString()).isEqualTo("Fever");
        assertThat(full.get("diagnosis").asString()).isEqualTo("Malaria");
        full.get("can").properties().forEach(e -> assertThat(e.getValue().asBoolean()).as(e.getKey()).isFalse());

        JsonNode bill = data(send(get(base + "/bills/" + visitBill), superAdmin, null).andExpect(status().isOk()));
        assertThat(bill.get("totals").get("paid").asLong()).isEqualTo(5000);
        bill.get("can").properties().forEach(e -> assertThat(e.getValue().asBoolean()).as(e.getKey()).isFalse());

        // Only openings of the record count as record views, not the visits and bills opened inside it.
        send(get(API + "/platform/hospitals/" + hospitalId + "/overview"), superAdmin, null)
                .andExpect(jsonPath("$.data.activity.recordViewsByTMedical").value(1));
        send(get(API + "/platform/audit").param("kind", "views"), superWith(Map.of(PlatformArea.SETTINGS, 1)), null)
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Viewed consultation (Super Admin)")))
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Viewed bill (Super Admin)")));
    }

    @Test
    void unpaidBillsShowNoPayButtonAndOtherPatientsRecordsAreNotReachable() throws Exception {
        String superAdmin = superWith(Map.of(PlatformArea.PATIENTS, 1));
        JsonNode reg = data(register(admin, patient("Tunde Lawal", "0803 930 0002")).andExpect(status().isCreated()));
        String patientId = reg.get("patient").get("id").asString();
        String unpaid = reg.get("bill").get("id").asString();
        String other = paidPatient("Kemi Ade", "0803 930 0003");

        JsonNode bill = data(send(get(API + "/platform/patients/" + patientId + "/bills/" + unpaid), superAdmin, null)
                .andExpect(status().isOk()));
        assertThat(bill.get("totals").get("balance").asLong()).isEqualTo(2000);
        assertThat(bill.get("can").get("pay").asBoolean()).isFalse();
        assertThat(bill.get("can").get("payOffline").asBoolean()).isFalse();

        send(get(API + "/platform/patients/" + other + "/bills/" + unpaid), superAdmin, null)
                .andExpect(status().isNotFound());
        send(get(API + "/platform/patients/" + other + "/consultations/CN-99999"), superAdmin, null)
                .andExpect(status().isNotFound());
        send(get(API + "/platform/patients/NOPE-000001"), superAdmin, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Patient not found."));

        send(get(API + "/platform/patients/" + patientId), superWith(Map.of(PlatformArea.HOSPITALS, 3)), null)
                .andExpect(status().isForbidden());
        send(get(API + "/platform/patients/" + patientId), admin, null).andExpect(status().isForbidden());
    }

    private String superWith(Map<PlatformArea, Integer> perms) throws Exception {
        int k = SEQ.incrementAndGet();
        PlatformRole role = platformRoles.save(new PlatformRole("PR-R" + k, "Records " + k, null, false, perms));
        SuperAdmin a = new SuperAdmin("SA-R" + k, "Records " + k, "records%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
