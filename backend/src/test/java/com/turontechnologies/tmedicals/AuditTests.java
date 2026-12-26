package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** The audit log (contract §15.1, §16.9). */
class AuditTests extends HospitalApiTestBase {

    private static final AtomicInteger READERS = new AtomicInteger();

    @Autowired private HospitalCalendar calendar;

    @Test
    void aHospitalSearchesItsOwnLogNewestFirstWithPatientNames() throws Exception {
        String patientId = data(register(admin, patient("Bola Ade", "0803 700 0001")))
                .get("patient").get("id").asString();
        String other = data(register(admin, patient("Chidi Okeke", "0803 700 0002")))
                .get("patient").get("id").asString();

        JsonNode all = data(send(get(API + "/audit?size=100"), admin, null).andExpect(status().isOk()));
        // Newest first: the second registration (patient and bill) comes before the first.
        assertThat(all.get("content").get(0).get("patientId").asString()).isEqualTo(other);
        assertThat(all.get("content").get(0).get("patientName").asString()).isEqualTo("Chidi Okeke");
        send(get(API + "/audit?size=100"), admin, null)
                .andExpect(jsonPath("$.data.content[*].hospitalId", everyItem(is(hospitalId))))
                .andExpect(jsonPath("$.data.content[*].hospitalName").doesNotExist());

        send(get(API + "/audit?patientId=" + patientId), admin, null)
                .andExpect(jsonPath("$.data.content[*].patientId", everyItem(is(patientId))))
                .andExpect(jsonPath("$.data.content[*].patientName", everyItem(is("Bola Ade"))))
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Patient registered")));
        send(get(API + "/audit").param("q", "patient REG"), admin, null)
                .andExpect(jsonPath("$.data.totalElements").value(2));
        send(get(API + "/audit").param("q", other.toLowerCase()), admin, null)
                .andExpect(jsonPath("$.data.content[*].patientId", everyItem(is(other))));
        send(get(API + "/audit?entity=Patient&entityId=" + other), admin, null)
                .andExpect(jsonPath("$.data.content[*].entityId", everyItem(is(other))));

        String adminId = all.get("content").get(0).get("by").get("id").asString();
        send(get(API + "/audit?byId=" + adminId), admin, null)
                .andExpect(jsonPath("$.data.content[*].by.id", everyItem(is(adminId))));

        String today = calendar.today().toString();
        String tomorrow = calendar.today().plusDays(1).toString();
        send(get(API + "/audit?from=" + tomorrow), admin, null).andExpect(jsonPath("$.data.totalElements").value(0));
        int forPatient = data(send(get(API + "/audit?patientId=" + patientId), admin, null)).get("totalElements").asInt();
        assertThat(forPatient).isGreaterThan(1);
        send(get(API + "/audit?from=" + today + "&to=" + today + "&patientId=" + patientId), admin, null)
                .andExpect(jsonPath("$.data.totalElements").value(forPatient));
        send(get(API + "/audit?from=" + tomorrow + "&to=" + today), admin, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The end date is before the start date."));

        // A staff member's activity carries patient names too.
        send(get(API + "/staff/" + adminId + "/activity"), admin, null)
                .andExpect(jsonPath("$.data.content[*].patientName", hasItem("Bola Ade")));

        send(get(API + "/audit"), staffToken(Map.of(Module.SETTINGS, 1)), null).andExpect(status().isOk());
        send(get(API + "/audit"), staffToken(Map.of(Module.PATIENTS, 3, Module.STAFF, 3)), null)
                .andExpect(status().isForbidden());
        send(get(API + "/platform/audit"), admin, null).andExpect(status().isForbidden());
    }

    @Test
    void thePlatformFiltersByHospitalAndBySuperAdmins() throws Exception {
        String reader = reader();
        send(get(API + "/platform/audit?where=" + hospitalId + "&size=100"), reader, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].hospitalId", everyItem(is(hospitalId))))
                .andExpect(jsonPath("$.data.content[*].hospitalName", everyItem(is("Hospital " + code))))
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Hospital onboarded")));

        // Hospital staff actions are left out of "By T-Medical staff".
        register(admin, patient("Dayo Bello", "0803 700 0003")).andExpect(status().isCreated());
        send(get(API + "/platform/audit?kind=super&size=100").param("where", hospitalId), reader, null)
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Hospital onboarded")))
                .andExpect(jsonPath("$.data.content[*].action", not(hasItem("Patient registered"))));
        send(get(API + "/platform/audit?where=platform&size=100"), reader, null)
                .andExpect(jsonPath("$.data.content[*].hospitalId").doesNotExist());
        send(get(API + "/platform/audit?kind=views").param("where", hospitalId), reader, null)
                .andExpect(jsonPath("$.data.totalElements").value(0));
        send(get(API + "/platform/audit?kind=other"), reader, null).andExpect(status().isBadRequest());

        send(get(API + "/platform/audit"), superAdmin(), null).andExpect(status().isForbidden());
        send(get(API + "/audit"), reader, null).andExpect(status().isForbidden());
    }

    @Test
    void theLogCantBeChanged() throws Exception {
        send(post(API + "/audit"), admin, Map.of()).andExpect(status().is4xxClientError());
    }

    /** A Super Admin who can read platform settings. */
    private String reader() throws Exception {
        int k = READERS.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-AU" + k, "Auditor " + k, null, false, Map.of(PlatformArea.SETTINGS, 1)));
        SuperAdmin a = new SuperAdmin("SA-AU" + k, "Auditor " + k, "auditor%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }
}
