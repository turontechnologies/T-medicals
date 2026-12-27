package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Platform users and roles (contract §16.7, §16.8). */
class PlatformUsersAndRolesTests extends HospitalApiTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final Map<PlatformArea, Integer> FULL = Map.of(PlatformArea.DASHBOARD, 1, PlatformArea.HOSPITALS, 3,
            PlatformArea.PATIENTS, 1, PlatformArea.FINANCE, 3, PlatformArea.SETTINGS, 3);
    private static final String ROLES = API + "/platform/roles";
    private static final String USERS = API + "/platform/users";

    @Test
    void rolesAreCreatedEditedAndDeleted() throws Exception {
        String owner = token(admin(role(FULL, false), "owner"));
        int k = SEQ.incrementAndGet();
        String name = "Auditor " + k;

        JsonNode created = data(send(post(ROLES), owner, Map.of("name", "  " + name + " ", "description", "Reads money.",
                        "perms", Map.of("dashboard", 1, "finance", 1)))
                .andExpect(status().isCreated()));
        String id = created.get("id").asString();
        assertThat(id).startsWith("PR-");
        assertThat(created.get("name").asString()).isEqualTo(name);
        assertThat(created.get("locked").asBoolean()).isFalse();
        assertThat(created.get("perms").get("finance").asInt()).isEqualTo(1);
        assertThat(created.get("perms").get("hospitals").asInt()).isZero();
        assertThat(created.get("userCount").asLong()).isZero();

        send(post(ROLES), owner, Map.of("name", name.toLowerCase(), "perms", Map.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A role called %s already exists.".formatted(name.toLowerCase())));
        send(post(ROLES), owner, Map.of("name", "Too much " + k, "perms", Map.of("patients", 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data['perms.patients']").value("Choose a level from 0 to 1."));
        send(post(ROLES), owner, Map.of("name", "Odd " + k, "perms", Map.of("payroll", 1)))
                .andExpect(status().isBadRequest());
        send(post(ROLES), owner, Map.of("name", " ", "perms", Map.of())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.name").value("Enter a name."));

        JsonNode edited = data(send(put(ROLES + "/" + id), owner, Map.of("name", name + " Plus", "description", "",
                        "perms", Map.of("dashboard", 1, "finance", 2, "hospitals", 1)))
                .andExpect(status().isOk()));
        assertThat(edited.get("perms").get("finance").asInt()).isEqualTo(2);
        assertThat(edited.get("description").asString()).isEmpty();
        send(get(API + "/platform/audit?where=platform"), owner, null)
                .andExpect(jsonPath("$.data.content[0].action").value("Platform role changed"));

        // One person holds the role, so it can't go until they move.
        admin(roles(id), "holder");
        JsonNode listed = data(send(get(ROLES), token(admin(role(Map.of(PlatformArea.SETTINGS, 1), false), "viewer")), null)
                .andExpect(status().isOk()));
        long count = -1;
        boolean lockedFirst = listed.get(0).get("locked").asBoolean() || !anyLocked(listed);
        for (JsonNode r : listed) if (r.get("id").asString().equals(id)) count = r.get("userCount").asLong();
        assertThat(count).isEqualTo(1);
        assertThat(lockedFirst).isTrue();
        send(delete(ROLES + "/" + id), owner, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("People still have this role. Move them to another role first."));

        String spare = data(send(post(ROLES), owner, Map.of("name", "Spare " + k, "perms", Map.of()))
                .andExpect(status().isCreated())).get("id").asString();
        send(delete(ROLES + "/" + spare), owner, null).andExpect(status().isOk());
        send(get(ROLES), owner, null).andExpect(jsonPath("$.data[*].id", not(hasItem(spare))));

        PlatformRole locked = role(FULL, true);
        send(put(ROLES + "/" + locked.getId()), owner, Map.of("name", "Renamed", "perms", Map.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This role can’t be changed."));
        send(delete(ROLES + "/" + locked.getId()), owner, null).andExpect(status().isConflict());

        // Nobody hands out more than they have, and managing roles needs settings 3.
        String limited = token(admin(role(Map.of(PlatformArea.SETTINGS, 3, PlatformArea.FINANCE, 1), false), "limited"));
        send(post(ROLES), limited, Map.of("name", "Escalate " + k, "perms", Map.of("hospitals", 3)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can’t give more access than you have yourself."));
        send(post(ROLES), limited, Map.of("name", "Fine " + k, "perms", Map.of("finance", 1)))
                .andExpect(status().isCreated());
        String editor = token(admin(role(Map.of(PlatformArea.SETTINGS, 2), false), "editor"));
        send(post(ROLES), editor, Map.of("name", "No " + k, "perms", Map.of())).andExpect(status().isForbidden());
        send(get(ROLES), admin, null).andExpect(status().isForbidden());
    }

    @Test
    void usersAreInvitedEditedAndDisabled() throws Exception {
        SuperAdmin me = admin(role(FULL, false), "manager");
        String owner = token(me);
        String readers = role(Map.of(PlatformArea.SETTINGS, 1), false).getId();
        String finance = role(Map.of(PlatformArea.FINANCE, 1), false).getId();
        int k = SEQ.incrementAndGet();
        String email = "kemi%d@tmedical.test".formatted(k);

        JsonNode u = data(send(post(USERS), owner, Map.of("name", " Kemi Adeleke ", "email", "  KEMI%d@TMedical.test ".formatted(k),
                        "phone", "0803 123 4567", "roleId", readers))
                .andExpect(status().isCreated()));
        String id = u.get("id").asString();
        assertThat(id).startsWith("SA-");
        assertThat(u.get("name").asString()).isEqualTo("Kemi Adeleke");
        assertThat(u.get("email").asString()).isEqualTo(email);
        assertThat(u.get("status").asString()).isEqualTo("Invited");
        assertThat(u.get("role").get("id").asString()).isEqualTo(readers);
        assertThat(u.has("lastSignIn")).isFalse();
        String invite = emailedToken();

        send(post(USERS), owner, Map.of("name", "Again", "email", email, "roleId", readers))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Someone already uses that email."));
        send(post(USERS), owner, Map.of("name", "", "email", "nope", "roleId", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.name").value("Enter their name."))
                .andExpect(jsonPath("$.data.email").value("Check the highlighted email address."))
                .andExpect(jsonPath("$.data.roleId").value("Choose a role."));
        send(post(USERS), owner, Map.of("name", "X", "email", "x%d@tmedical.test".formatted(k), "roleId", "PR-NOPE"))
                .andExpect(status().isBadRequest());

        send(get(USERS).param("q", "kemi adeleke").param("status", "Invited"), owner, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(id)));
        send(get(USERS).param("q", "kemi adeleke").param("status", "Disabled"), owner, null)
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(id))));

        send(post(USERS + "/" + id + "/password-reset"), owner, null).andExpect(status().isConflict());
        send(post(USERS + "/" + id + "/invite"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invite sent to %s.".formatted(email)));
        invite = emailedToken();
        send(post(API + "/auth/accept-invite"), null, Map.of("token", invite, "password", PASSWORD))
                .andExpect(status().isOk());
        String kemi = token(email);
        send(get(API + "/platform/settings"), kemi, null).andExpect(status().isOk());
        send(post(USERS + "/" + id + "/invite"), owner, null).andExpect(status().isConflict());
        send(post(USERS + "/" + id + "/password-reset"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password reset link sent to %s.".formatted(email)));

        JsonNode edited = data(send(patch(USERS + "/" + id), owner, Map.of("name", "Kemi A.", "phone", "", "roleId", finance))
                .andExpect(status().isOk()));
        assertThat(edited.get("name").asString()).isEqualTo("Kemi A.");
        assertThat(edited.get("phone").asString()).isEmpty();
        assertThat(edited.get("role").get("id").asString()).isEqualTo(finance);
        assertThat(edited.get("status").asString()).isEqualTo("Active");
        // The new role applies on their next request.
        send(get(API + "/platform/settings"), kemi, null).andExpect(status().isForbidden());
        send(get(API + "/platform/finance"), kemi, null).andExpect(status().isOk());
        send(patch(USERS + "/" + id), owner, Map.of("email", "other%d@tmedical.test".formatted(k)))
                .andExpect(status().isConflict());
        send(patch(USERS + "/" + me.getId()), owner, Map.of("roleId", finance))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can’t change your own role."));

        JsonNode off = data(send(put(USERS + "/" + id + "/status"), owner, Map.of("status", "Disabled"))
                .andExpect(status().isOk()));
        assertThat(off.get("status").asString()).isEqualTo("Disabled");
        send(get(API + "/platform/finance"), kemi, null).andExpect(status().isUnauthorized());
        send(post(USERS + "/" + id + "/password-reset"), owner, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This account is disabled. Enable it first."));
        send(get(API + "/platform/audit?where=platform"), owner, null)
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Platform user disabled")))
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Platform user updated")))
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Platform user invited")));
        JsonNode on = data(send(put(USERS + "/" + id + "/status"), owner, Map.of("status", "Active"))
                .andExpect(status().isOk()));
        assertThat(on.get("status").asString()).isEqualTo("Active");
        send(put(USERS + "/" + me.getId() + "/status"), owner, Map.of("status", "Disabled"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can’t disable your own account."));
        send(put(USERS + "/" + id + "/status"), owner, Map.of("status", "Gone")).andExpect(status().isBadRequest());

        String limited = token(admin(role(Map.of(PlatformArea.SETTINGS, 3), false), "limited"));
        send(post(USERS), limited, Map.of("name", "Fin", "email", "fin%d@tmedical.test".formatted(k), "roleId", finance))
                .andExpect(status().isForbidden());
        send(put(USERS + "/" + me.getId() + "/status"), limited, Map.of("status", "Disabled"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can’t change someone who has more access than you."));
        send(get(USERS), token(admin(role(Map.of(PlatformArea.SETTINGS, 2), false), "editor")), null)
                .andExpect(status().isOk());
        send(post(USERS), token(admin(role(Map.of(PlatformArea.SETTINGS, 2), false), "editor")),
                Map.of("name", "N", "email", "n%d@tmedical.test".formatted(k), "roleId", readers))
                .andExpect(status().isForbidden());
        send(get(USERS), admin, null).andExpect(status().isForbidden());
    }

    @Test
    void theLastFullAccessSuperAdminStays() throws Exception {
        PlatformRole locked = role(FULL, true);
        PlatformRole other = role(Map.of(PlatformArea.DASHBOARD, 1), false);
        SuperAdmin last = admin(locked, "last");
        // Make this the only active full-access Super Admin.
        for (SuperAdmin a : superAdmins.findAll()) {
            if (a.getRole().isLocked() && a.getStatus() == AccountStatus.ACTIVE && !a.getId().equals(last.getId())) {
                a.disable();
                superAdmins.save(a);
            }
        }
        String manager = token(admin(role(FULL, false), "peer"));
        send(put(USERS + "/" + last.getId() + "/status"), manager, Map.of("status", "Disabled"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Keep at least one active Super Admin with full access."));
        send(patch(USERS + "/" + last.getId()), manager, Map.of("roleId", other.getId()))
                .andExpect(status().isConflict());

        admin(locked, "second");
        send(put(USERS + "/" + last.getId() + "/status"), manager, Map.of("status", "Disabled"))
                .andExpect(status().isOk());
    }

    private static boolean anyLocked(JsonNode roles) {
        for (JsonNode r : roles) if (r.get("locked").asBoolean()) return true;
        return false;
    }

    private PlatformRole roles(String id) {
        return platformRoles.findById(id).orElseThrow();
    }

    private PlatformRole role(Map<PlatformArea, Integer> perms, boolean locked) {
        int k = SEQ.incrementAndGet();
        return platformRoles.save(new PlatformRole("PR-U" + k, "Users role " + k, null, locked, perms));
    }

    /** An active Super Admin with a password. */
    private SuperAdmin admin(PlatformRole role, String who) {
        int k = SEQ.incrementAndGet();
        SuperAdmin a = new SuperAdmin("SA-U" + k, who + " " + k, "%s%d@tmedical.test".formatted(who, k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return superAdmins.save(a);
    }

    private String token(SuperAdmin a) throws Exception {
        return token(a.getEmail());
    }
}
