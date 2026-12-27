package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Staff management (contract §11). */
class StaffTests extends HospitalApiTestBase {

    @org.springframework.beans.factory.annotation.Autowired
    private com.turontechnologies.tmedicals.common.time.HospitalCalendar calendar;

    @Test
    void addingSomeoneInvitesThemAndTheirRoleSetsTheDepartment() throws Exception {
        send(get(API + "/staff/email-available?email=kemi@hsh.test"), admin, null)
                .andExpect(jsonPath("$.data.available").value(true));
        JsonNode s = data(send(post(API + "/staff"), admin, newStaff("Kemi Ade", "Kemi@HSH.test", "doctor"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Kemi Ade added. An invite was sent to kemi@hsh.test.")));
        String id = s.get("id").asString();
        assertThat(id).startsWith(code + "-ST");
        assertThat(s.get("departments").get(0).asString()).isEqualTo("Consultation");
        assertThat(s.get("role").get("name").asString()).isEqualTo("Doctor");
        assertThat(s.get("account").get("status").asString()).isEqualTo("Invited");
        assertThat(s.get("account").has("lastSignIn")).isTrue();
        assertThat(s.get("nok").get("relationship").asString()).isEqualTo("Sibling");
        assertThat(s.get("can").get("suspend").asBoolean()).isTrue();

        send(post(API + "/auth/accept-invite"), null, Map.of("token", emailedToken(), "password", PASSWORD))
                .andExpect(status().isOk());
        String kemi = token("kemi@hsh.test");
        assertThat(kemi).isNotBlank();
        send(get(API + "/staff/" + id), admin, null).andExpect(jsonPath("$.data.account.status").value("Active"));

        send(get(API + "/staff/email-available?email=KEMI@hsh.test"), admin, null)
                .andExpect(jsonPath("$.data.available").value(false));
        send(post(API + "/staff"), admin, newStaff("Other", "kemi@hsh.test", "doctor"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Someone already uses that email."));
        Map<String, Object> bad = newStaff("X", "not-an-email", "nope");
        bad.remove("employedAt");
        send(post(API + "/staff"), admin, bad)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.email").value("Check the email address."))
                .andExpect(jsonPath("$.data.employedAt").value("Enter the employment date."));
        send(post(API + "/staff"), admin, newStaff("X", "x@hsh.test", "nope"))
                .andExpect(jsonPath("$.data.roleId").value("Choose a role."));
    }

    @Test
    void onlyAGlobalAdminCanMakeOrChangeAGlobalAdmin() throws Exception {
        String manager = staffToken(Map.of(Module.STAFF, 2));
        send(post(API + "/staff"), manager, newStaff("Bad Idea", "bad@hsh.test", "admin"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only a Global Admin can give someone the Global Admin role."));
        String adminId = idOf("Ada Admin");
        send(patch(API + "/staff/" + adminId), manager, Map.of("email", "mine@hsh.test"))
                .andExpect(status().isForbidden());
        send(put(API + "/staff/" + adminId + "/status"), manager, Map.of("status", "Suspended"))
                .andExpect(status().isForbidden());
        send(get(API + "/staff/" + adminId), manager, null)
                .andExpect(jsonPath("$.data.can.edit").value(false));

        send(put(API + "/staff/" + adminId + "/status"), admin, Map.of("status", "Suspended"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can’t suspend yourself."));
        send(patch(API + "/staff/" + adminId), admin, Map.of("roleId", hospitalId + "-doctor"))
                .andExpect(jsonPath("$.message").value("You can’t change your own role."));
        send(get(API + "/staff/" + adminId), admin, null).andExpect(jsonPath("$.data.can.suspend").value(false));
    }

    @Test
    void editingChangesOnlyWhatIsSentAndIsAudited() throws Exception {
        String id = data(send(post(API + "/staff"), admin, newStaff("Tunde Bello", "tunde@hsh.test", "reception"))
                .andExpect(status().isCreated())).get("id").asString();
        sendRaw(patch(API + "/staff/" + id), admin, "{\"phone\": null, \"roleId\": null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.phone").value("Enter a phone number."))
                .andExpect(jsonPath("$.data.roleId").value("Choose a role."));
        sendRaw(patch(API + "/staff/" + id), admin, "{\"title\": \" \"}")
                .andExpect(jsonPath("$.data.title").value("Enter a job title."));

        sendRaw(patch(API + "/staff/" + id), admin, "{\"title\": \"Senior Pharmacist\", \"address\": null, "
                        + "\"roleId\": \"" + hospitalId + "-pharmacist\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departments[0]").value("Pharmacy"))
                .andExpect(jsonPath("$.data.title").value("Senior Pharmacist"))
                .andExpect(jsonPath("$.data.phone").value("0803 111 2222"))
                .andExpect(jsonPath("$.data.address").doesNotExist());

        JsonNode activity = data(send(get(API + "/staff/" + idOf("Ada Admin") + "/activity"), admin, null)
                .andExpect(status().isOk()));
        JsonNode latest = activity.get("content").get(0);
        assertThat(latest.get("action").asString()).isEqualTo("Staff updated");
        assertThat(latest.get("entityId").asString()).isEqualTo(id);
        assertThat(latest.get("changes").valueStream().map(c -> c.get("field").asString()).toList())
                .containsExactlyInAnyOrder("Title", "Address", "Role");

        send(get(API + "/staff?department=Pharmacy&q=tunde"), admin, null)
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].nok").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].dob").doesNotExist());
        send(get(API + "/staff?department=Consultation&q=tunde"), admin, null)
                .andExpect(jsonPath("$.data.content", hasSize(0)));
        send(get(API + "/staff?status=Gone"), admin, null).andExpect(status().isBadRequest());
    }

    @Test
    void suspendingEndsSessionsBlocksSignInAndClearsFutureShifts() throws Exception {
        String nurse = staffToken(Map.of(Module.ROSTER, 1), Set.of(Department.CONSULTATION));
        String nurseId = lastStaffId;
        LocalDate today = calendar.today();
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(
                shift(today.minusDays(1), nurseId), shift(today, nurseId), shift(today.plusDays(3), nurseId))))
                .andExpect(status().isOk());

        send(put(API + "/staff/" + nurseId + "/status"), admin, Map.of("status", "Suspended"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Suspended"))
                .andExpect(jsonPath("$.data.account.status").value("Disabled"));
        send(get(API + "/auth/me"), nurse, null).andExpect(status().isUnauthorized());
        send(post(API + "/auth/login"), null, Map.of("email", emailOf(nurseId), "password", PASSWORD))
                .andExpect(status().is4xxClientError());

        JsonNode days = data(send(get(API + "/staff/" + nurseId + "/shifts?from=" + today.minusDays(1) + "&to="
                + today.plusDays(3)), admin, null)).get("days");
        assertThat(days.get(0).get("shift").isNull()).isFalse();
        assertThat(days.get(1).get("shift").isNull()).isTrue();
        assertThat(days.get(4).get("shift").isNull()).isTrue();
        send(get(API + "/staff?status=Suspended"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(nurseId)));

        send(put(API + "/staff/" + nurseId + "/status"), admin, Map.of("status", "Active"))
                .andExpect(jsonPath("$.data.account.status").value("Active"));
        assertThat(token(emailOf(nurseId))).isNotBlank();
        send(put(API + "/staff/" + nurseId + "/status"), admin, Map.of("status", "Gone"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theWorkTabDependsOnWhatThePersonDoes() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3, Module.PATIENTS, 1), Set.of(Department.CONSULTATION));
        String doctorId = lastStaffId;
        String clerk = staffToken(Map.of(Module.PATIENTS, 3, Module.FINANCE, 2));
        String clerkId = lastStaffId;
        String pharmacistId = staffIdWith(Map.of(Module.PHARMACY, 2));

        JsonNode created = data(register(clerk, patient("Amaka Obi", "0803 500 0001")).andExpect(status().isCreated()));
        String patientId = created.get("patient").get("id").asString();
        pay(clerk, created.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctorId))
                .andExpect(status().isCreated()));
        pay(clerk, booked.get("bill").get("id").asString(), 5000, "Cash", null).andExpect(status().isOk());
        String consultationId = booked.get("consultation").get("id").asString();
        send(post(API + "/consultations/" + consultationId + "/start"), doctor, null).andExpect(status().isOk());
        send(post(API + "/consultations/" + consultationId + "/complete"), doctor,
                Map.of("notes", Map.of("diagnosis", "Malaria"))).andExpect(status().isOk());

        JsonNode work = data(send(get(API + "/staff/" + doctorId + "/work"), admin, null).andExpect(status().isOk()));
        assertThat(work.get("kind").asString()).isEqualTo("consultations");
        assertThat(stats(work)).containsEntry("Seen today", "1").containsEntry("Waiting now", "0")
                .containsEntry("Patients all time", "1");
        assertThat(work.get("rows").get("content").get(0).get("diagnosis").asString()).isEqualTo("Malaria");
        assertThat(work.get("rows").get("content").get(0).get("patient").get("name").asString()).isEqualTo("Amaka Obi");

        work = data(send(get(API + "/staff/" + clerkId + "/work"), admin, null));
        assertThat(work.get("kind").asString()).isEqualTo("registrations");
        assertThat(stats(work)).containsEntry("Registered today", "1").containsEntry("Payments taken today", "2")
                .containsEntry("Collected today", "₦7,000");
        assertThat(work.get("rows").get("content").get(0).get("id").asString()).isEqualTo(patientId);

        work = data(send(get(API + "/staff/" + pharmacistId + "/work"), admin, null));
        assertThat(work.get("kind").asString()).isEqualTo("dispensings");
        assertThat(work.get("rows").get("totalElements").asInt()).isZero();

        send(get(API + "/staff/" + doctorId + "/work"), doctor, null).andExpect(status().isForbidden());
        send(get(API + "/staff/NOPE-ST9/work"), admin, null).andExpect(status().isNotFound());
        send(get(API + "/staff?q=" + doctorId.toLowerCase()), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(doctorId)))
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(clerkId))));
    }

    /* ---------- Helpers ---------- */

    private Map<String, Object> newStaff(String name, String email, String roleKey) {
        return new HashMap<>(Map.ofEntries(
                Map.entry("name", name), Map.entry("title", "Medical Officer"), Map.entry("email", email),
                Map.entry("phone", "0803 111 2222"), Map.entry("sex", "Female"), Map.entry("dob", "1988-06-12"),
                Map.entry("employedAt", "2021-03-01"), Map.entry("licence", "MDCN/12345"),
                Map.entry("address", "2 Road"), Map.entry("roleId", hospitalId + "-" + roleKey),
                Map.entry("nok", Map.of("name", "Tola Ade", "relationship", "Sibling", "phone", "0803 999 0000"))));
    }

    private Map<String, Object> shift(LocalDate day, String staffId) {
        return Map.of("date", day.toString(), "staffId", staffId, "start", "07:00", "end", "15:00");
    }

    private String idOf(String name) throws Exception {
        return data(send(get(API + "/staff").param("q", name), admin, null))
                .get("content").get(0).get("id").asString();
    }

    private String emailOf(String staffId) throws Exception {
        return data(send(get(API + "/staff/" + staffId), admin, null)).get("email").asString();
    }

    private String staffIdWith(Map<Module, Integer> perms) throws Exception {
        staffToken(perms);
        return lastStaffId;
    }

    private static Map<String, String> stats(JsonNode work) {
        Map<String, String> out = new HashMap<>();
        work.get("stats").forEach(s -> out.put(s.get("label").asString(), s.get("value").asString()));
        return out;
    }
}
