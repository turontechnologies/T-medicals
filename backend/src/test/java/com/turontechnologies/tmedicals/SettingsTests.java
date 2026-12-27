package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Hospital settings (contract §13). */
class SettingsTests extends HospitalApiTestBase {

    @Test
    void theHospitalEditsItsOwnDetailsButNotItsCodeOrCurrency() throws Exception {
        send(get(API + "/settings/hospital"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(code))
                .andExpect(jsonPath("$.data.status").doesNotExist())
                .andExpect(jsonPath("$.data.admins").doesNotExist());
        send(patch(API + "/settings/hospital"), admin, Map.of("name", "Hope Specialist Hospital", "beds", 40))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Hope Specialist Hospital"))
                .andExpect(jsonPath("$.data.beds").value(40));
        send(patch(API + "/settings/hospital"), admin, Map.of("code", "ZZZ"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The hospital code can’t change. It’s part of every patient ID."));
        send(patch(API + "/settings/hospital"), admin, Map.of("currency", "USD")).andExpect(status().isConflict());

        String viewer = staffToken(Map.of(Module.SETTINGS, 1));
        send(get(API + "/settings/hospital"), viewer, null).andExpect(status().isOk());
        send(patch(API + "/settings/hospital"), viewer, Map.of("beds", 1)).andExpect(status().isForbidden());
        send(get(API + "/settings/hospital"), staffToken(Map.of(Module.PATIENTS, 3)), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void feesChangeWhatNewBillsChargeAndArchivedItemsCantBeBooked() throws Exception {
        send(put(API + "/settings/fees/registration"), admin, Map.of("amount", 2500))
                .andExpect(jsonPath("$.data.registration").value(2500));
        send(put(API + "/settings/fees/registration"), admin, Map.of("amount", -1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.amount").value("Enter a fee of at least ₦0."));
        register(admin, patient("Bola Ade", "0803 600 0001"))
                .andExpect(jsonPath("$.data.bill.totals.total").value(2500));

        JsonNode type = data(send(post(API + "/settings/fees/consult-types"), admin,
                        Map.of("name", "Specialist consultation", "fee", 15000))
                .andExpect(status().isCreated()));
        String typeId = type.get("id").asString();
        assertThat(typeId).isEqualTo("specialistconsultation");
        send(post(API + "/settings/fees/consult-types"), admin, Map.of("name", "specialist CONSULTATION", "fee", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A consultation type called specialist CONSULTATION already exists."));
        send(post(API + "/settings/fees/consult-types"), admin, Map.of("name", " ", "fee", 1))
                .andExpect(jsonPath("$.data.name").value("Enter a name."));
        send(patch(API + "/settings/fees/consult-types/" + typeId), admin, Map.of("fee", 16000))
                .andExpect(jsonPath("$.data.fee").value(16000))
                .andExpect(jsonPath("$.data.name").value("Specialist consultation"));

        // The booking dialog reads the types with patients 2.
        String clerk = staffToken(Map.of(Module.PATIENTS, 2, Module.CONSULTATION, 2));
        send(get(API + "/settings/fees"), clerk, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registration").value(2500))
                .andExpect(jsonPath("$.data.consultTypes[*].id", hasItem(typeId)))
                .andExpect(jsonPath("$.data.labTestCount").value(13));
        send(get(API + "/settings/fees"), staffToken(Map.of(Module.ROSTER, 3)), null).andExpect(status().isForbidden());

        send(put(API + "/settings/fees/consult-types/" + typeId + "/archived"), admin, Map.of("archived", true))
                .andExpect(jsonPath("$.data.archived").value(true));
        JsonNode created = data(register(admin, patient("Chidi Okeke", "0803 600 0002")));
        pay(admin, created.get("bill").get("id").asString(), 2500, "Cash", null).andExpect(status().isOk());
        send(post(API + "/consultations"), admin,
                        Map.of("patientId", created.get("patient").get("id").asString(), "typeId", typeId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.typeId").value("Choose an active consultation type."));
        for (String id : List.of("general", "followup"))
            send(put(API + "/settings/fees/consult-types/" + id + "/archived"), admin, Map.of("archived", true))
                    .andExpect(status().isOk());
        send(put(API + "/settings/fees/consult-types/specialist/archived"), admin, Map.of("archived", true))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Keep at least one active consultation type."));
    }

    @Test
    void labTestsCanBeSearchedAddedAndArchived() throws Exception {
        String doctor = staffToken(Map.of(Module.CONSULTATION, 3), Set.of(Department.CONSULTATION));
        send(get(API + "/settings/fees/lab-tests?q=blood&size=100"), doctor, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(3)))
                .andExpect(jsonPath("$.data.content[0].name").value("Fasting Blood Sugar"));
        JsonNode t = data(send(post(API + "/settings/fees/lab-tests"), admin,
                        Map.of("name", "Thyroid Panel", "price", 12000, "unit", "mIU/L", "range", "0.4 – 4.0"))
                .andExpect(status().isCreated()));
        assertThat(t.get("id").asString()).isEqualTo("thyroidpanel");
        send(post(API + "/settings/fees/lab-tests"), admin, Map.of("name", "Thyroid panel", "price", 1))
                .andExpect(status().isConflict());
        send(post(API + "/settings/fees/lab-tests"), admin, Map.of("name", "X"))
                .andExpect(jsonPath("$.data.price").value("Enter a price of at least ₦0."));
        send(put(API + "/settings/fees/lab-tests/mp/archived"), admin, Map.of("archived", true))
                .andExpect(status().isOk());
        send(get(API + "/settings/fees/lab-tests?archived=true"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem("mp")));
        send(get(API + "/settings/fees/lab-tests?size=100"), admin, null)
                .andExpect(jsonPath("$.data.totalElements").value(13))
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem("mp"))));
        send(patch(API + "/settings/fees/lab-tests/nope"), admin, Map.of("price", 1)).andExpect(status().isNotFound());
        send(post(API + "/settings/fees/lab-tests"), doctor, Map.of("name", "Y", "price", 1))
                .andExpect(status().isForbidden());
    }

    @Test
    void rolesCanBeCreatedChangedAndDeletedAndTakeEffectAtOnce() throws Exception {
        JsonNode roles = data(send(get(API + "/settings/roles"), admin, null).andExpect(status().isOk()));
        assertThat(roles.get(0).get("name").asString()).isEqualTo("Global Admin");
        assertThat(roles.get(0).get("locked").asBoolean()).isTrue();
        assertThat(roles.get(0).get("staffCount").asInt()).isEqualTo(1);
        send(get(API + "/settings/modules"), admin, null)
                .andExpect(jsonPath("$.data", hasSize(8)))
                .andExpect(jsonPath("$.data[0].levels[2]").value("Register & book"));

        JsonNode role = data(send(post(API + "/settings/roles"), admin, Map.of("name", "Triage nurse",
                        "perms", Map.of("patients", 2, "consultation", 1)))
                .andExpect(status().isCreated()));
        String roleId = role.get("id").asString();
        assertThat(role.get("perms").get("pharmacy").asInt()).isZero();
        assertThat(role.get("hospitalId").asString()).isEqualTo(hospitalId);
        send(post(API + "/settings/roles"), admin, Map.of("name", "triage NURSE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A role called triage NURSE already exists."));
        send(post(API + "/settings/roles"), admin, Map.of("name", "Bad", "perms", Map.of("patients", 4)))
                .andExpect(jsonPath("$.data['perms.patients']").value("Choose a level from 0 to 3."));

        String person = staffToken(Map.of(Module.ROSTER, 1));
        String personId = lastStaffId;
        send(put(API + "/settings/users/" + personId + "/role"), admin, Map.of("roleId", roleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departments[0]").value("Counter / Reception"));
        send(get(API + "/auth/me"), person, null)
                .andExpect(jsonPath("$.data.perms.patients").value(2))
                .andExpect(jsonPath("$.data.perms.roster").value(0));

        send(put(API + "/settings/roles/" + roleId), admin, Map.of("name", "Triage nurse",
                        "perms", Map.of("pharmacy", 3)))
                .andExpect(status().isOk());
        send(get(API + "/auth/me"), person, null).andExpect(jsonPath("$.data.perms.pharmacy").value(3));
        send(get(API + "/staff/" + personId), admin, null).andExpect(jsonPath("$.data.departments[0]").value("Pharmacy"));

        String adminRole = hospitalId + "-admin";
        send(put(API + "/settings/roles/" + adminRole), admin, Map.of("name", "Global Admin"))
                .andExpect(jsonPath("$.message").value("The Global Admin role always has full access."));
        send(delete(API + "/settings/roles/" + adminRole), admin, null)
                .andExpect(jsonPath("$.message").value("The Global Admin role can’t be deleted."));
        send(delete(API + "/settings/roles/" + roleId), admin, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Staff still have this role. Move them to another role first."));
        send(put(API + "/settings/users/" + personId + "/role"), admin, Map.of("roleId", hospitalId + "-reception"))
                .andExpect(status().isOk());
        send(delete(API + "/settings/roles/" + roleId), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        String manager = staffToken(Map.of(Module.SETTINGS, 2));
        send(post(API + "/settings/roles"), manager, Map.of("name", "Nope")).andExpect(status().isForbidden());
    }

    @Test
    void accountsCanBeDisabledReinvitedAndReset() throws Exception {
        String kemiId = data(send(post(API + "/staff"), admin, Map.of("name", "Kemi Ade", "title", "Nurse",
                        "email", "kemi@settings.test", "phone", "0803", "sex", "Female", "employedAt", "2022-01-01",
                        "roleId", hospitalId + "-reception"))
                .andExpect(status().isCreated())).get("id").asString();
        emailedToken();
        send(get(API + "/settings/users?status=Invited"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(kemiId)));
        send(post(API + "/settings/users/" + kemiId + "/password-reset"), admin, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This person hasn’t accepted their invite yet. Resend the invite instead."));
        send(post(API + "/settings/users/" + kemiId + "/invite"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invite sent to kemi@settings.test."));
        send(post(API + "/auth/accept-invite"), null, Map.of("token", emailedToken(), "password", PASSWORD))
                .andExpect(status().isOk());
        String kemi = token("kemi@settings.test");
        send(post(API + "/settings/users/" + kemiId + "/invite"), admin, null).andExpect(status().isConflict());

        send(put(API + "/settings/users/" + kemiId + "/account"), admin, Map.of("status", "Disabled"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.account.status").value("Disabled"))
                .andExpect(jsonPath("$.data.status").value("Active"));
        send(get(API + "/auth/me"), kemi, null).andExpect(status().isUnauthorized());
        send(post(API + "/auth/login"), null, Map.of("email", "kemi@settings.test", "password", PASSWORD))
                .andExpect(status().is4xxClientError());
        send(get(API + "/settings/users?status=Disabled"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(kemiId)));
        send(post(API + "/settings/users/" + kemiId + "/password-reset"), admin, null)
                .andExpect(jsonPath("$.message").value("This account is disabled. Enable it first."));

        send(put(API + "/settings/users/" + kemiId + "/account"), admin, Map.of("status", "Active"))
                .andExpect(jsonPath("$.data.account.status").value("Active"));
        assertThat(token("kemi@settings.test")).isNotBlank();
        send(post(API + "/settings/users/" + kemiId + "/password-reset"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password reset link sent to kemi@settings.test."));

        String adminId = data(send(get(API + "/settings/users").param("q", "Ada Admin"), admin, null))
                .get("content").get(0).get("id").asString();
        send(put(API + "/settings/users/" + adminId + "/account"), admin, Map.of("status", "Disabled"))
                .andExpect(jsonPath("$.message").value("You can’t disable your own account."));
        String other = staffToken(Map.of(Module.SETTINGS, 3));
        send(put(API + "/settings/users/" + adminId + "/account"), other, Map.of("status", "Disabled"))
                .andExpect(status().isForbidden());
        send(put(API + "/settings/users/" + kemiId + "/role"), other, Map.of("roleId", hospitalId + "-admin"))
                .andExpect(status().isForbidden());
        Map<String, Object> bad = new HashMap<>(Map.of("status", "Gone"));
        send(put(API + "/settings/users/" + kemiId + "/account"), admin, bad).andExpect(status().isBadRequest());
        send(get(API + "/settings/users"), staffToken(Map.of(Module.SETTINGS, 2)), null).andExpect(status().isForbidden());
    }
}
