package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformRoleRepository;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Drives the API over HTTP, from a platform admin onboarding a hospital to its admin signing in. */
class AuthAndOnboardingTests extends ApiTestBase {

    private static final String API = "/api/v1";
    private static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger HOSPITALS = new AtomicInteger();
    private static final AtomicInteger ADMINS = new AtomicInteger(100);

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired SuperAdminRepository admins;
    @Autowired PlatformRoleRepository platformRoles;
    @Autowired AuditEntryRepository audit;
    @Autowired PasswordEncoder passwords;

    private int n;
    private String code;
    private String adminEmail;

    @BeforeEach
    void uniqueNames() {
        n = HOSPITALS.incrementAndGet();
        code = "T" + (char) ('A' + n / 26) + (char) ('A' + n % 26);
        adminEmail = "admin%d@hospital.test".formatted(n);
    }

    /* ---------- The whole journey ---------- */

    @Test
    void hospitalAdminCanSignInOnlyAfterActivationAndInvite() throws Exception {
        String superToken = superAdmin(3);
        JsonNode hospital = onboard(superToken);
        String id = hospital.get("id").asString();
        assertThat(hospital.get("status").asString()).isEqualTo("Pending");
        assertThat(hospital.at("/admins/0/accountStatus").isMissingNode()).isTrue();
        assertThat(hospital.get("code").asString()).isEqualTo(code);
        verify(mailSender, after(200).never()).send(any(SimpleMailMessage.class));

        activate(superToken, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Active"))
                .andExpect(jsonPath("$.data.stats.staff").value(1))
                .andExpect(jsonPath("$.data.admins[0].accountStatus").value("Invited"));

        String invite = emailedToken("accept-invite");
        login(adminEmail, PASSWORD).andExpect(status().isUnauthorized());
        setPassword("accept-invite", invite, PASSWORD).andExpect(status().isOk());

        JsonNode session = data(login("  " + adminEmail.toUpperCase() + " ", PASSWORD).andExpect(status().isOk()));
        assertThat(session.at("/me/lastSignIn").isMissingNode()).isTrue();
        assertThat(session.at("/me/account/lastSignIn").asString()).isNotBlank();
        send(get(API + "/auth/me"), session.get("accessToken").asString(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("staff"))
                .andExpect(jsonPath("$.data.id").value(code + "-ST001"))
                .andExpect(jsonPath("$.data.role").value("Global Admin"))
                .andExpect(jsonPath("$.data.perms.settings").value(3))
                .andExpect(jsonPath("$.data.departments[0]").value("Administration"))
                .andExpect(jsonPath("$.data.account.status").value("Active"))
                .andExpect(jsonPath("$.data.hospital.code").value(code))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());

        assertThat(audit.findByEntityAndEntityIdOrderByAtDesc("Hospital", id))
                .extracting("action")
                .containsExactlyInAnyOrder("Hospital onboarded", "Hospital activated");
        assertThat(audit.findByEntityAndEntityIdOrderByAtDesc("User", code + "-ST001"))
                .extracting("action")
                .containsExactlyInAnyOrder("Account activated", "Signed in");
    }

    /* ---------- Access ---------- */

    @Test
    void protectedEndpointsNeedAValidToken() throws Exception {
        send(get(API + "/auth/me"), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").isNotEmpty());
        send(get(API + "/auth/me"), "not.a.token", null).andExpect(status().isUnauthorized());
        String token = superAdmin(3);
        send(get(API + "/auth/me"), token.substring(0, token.length() - 4) + "AAAA", null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anExpiredTokenDoesNotBlockSigningIn() throws Exception {
        String email = saveSuperAdmin(3);
        send(post(API + "/auth/login"), "expired.or.garbage", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk());
    }

    @Test
    void hospitalStaffCannotReachThePlatform() throws Exception {
        String staffToken = activeHospitalAdmin(superAdmin(3)).staffToken();
        send(get(API + "/platform/hospitals"), staffToken, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only T-Medical admins can do this."));
    }

    @Test
    void platformLevelsAreEnforced() throws Exception {
        String id = onboard(superAdmin(3)).get("id").asString();

        String viewer = superAdmin(1);
        send(get(API + "/platform/hospitals/" + id), viewer, null).andExpect(status().isOk());
        send(patch(API + "/platform/hospitals/" + id), viewer, Map.of("name", "X")).andExpect(status().isForbidden());

        String editor = superAdmin(2);
        send(patch(API + "/platform/hospitals/" + id), editor, Map.of("name", "X")).andExpect(status().isOk());
        activate(editor, id)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("Your role can’t activate or suspend hospitals. Ask a Super Admin for access."));

        send(get(API + "/platform/hospitals"), superAdmin(0), null).andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
        String email = saveSuperAdmin(3);
        String wrong = login(email, "nope").andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        String unknown = login("nobody@nowhere.test", "nope").andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(wrong).get("message")).isEqualTo(json.readTree(unknown).get("message"));
    }

    /* ---------- Sessions ---------- */

    @Test
    void refreshRotatesAndReplayingAnOldTokenEndsTheSession() throws Exception {
        String email = saveSuperAdmin(3);
        JsonNode first = data(login(email, PASSWORD));
        JsonNode second = data(refresh(first.get("refreshToken").asString()).andExpect(status().isOk()));
        String access = second.get("accessToken").asString();
        send(get(API + "/auth/me"), access, null).andExpect(status().isOk());

        refresh(first.get("refreshToken").asString()).andExpect(status().isUnauthorized());
        refresh(second.get("refreshToken").asString()).andExpect(status().isUnauthorized());
        send(get(API + "/auth/me"), access, null).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsTheSessionAtOnce() throws Exception {
        JsonNode session = data(login(saveSuperAdmin(3), PASSWORD));
        String access = session.get("accessToken").asString();
        send(post(API + "/auth/logout"), access, null).andExpect(status().isOk());
        send(get(API + "/auth/me"), access, null).andExpect(status().isUnauthorized());
        refresh(session.get("refreshToken").asString()).andExpect(status().isUnauthorized());
    }

    @Test
    void suspendingAHospitalLocksItsStaffOutUntilReactivated() throws Exception {
        String superToken = superAdmin(3);
        Active h = activeHospitalAdmin(superToken);
        setStatus(superToken, h.id(), "Suspended").andExpect(status().isOk());

        send(get(API + "/auth/me"), h.staffToken(), null).andExpect(status().isUnauthorized());
        login(adminEmail, PASSWORD).andExpect(status().isForbidden());

        reset(mailSender);
        setStatus(superToken, h.id(), "Active").andExpect(jsonPath("$.data.stats.staff").value(1));
        login(adminEmail, PASSWORD).andExpect(status().isOk());
        verify(mailSender, after(200).never()).send(any(SimpleMailMessage.class));
    }

    /* ---------- Emailed links ---------- */

    @Test
    void passwordResetWorksOnceAndSignsOutOldSessions() throws Exception {
        String email = saveSuperAdmin(3);
        String access = data(login(email, PASSWORD)).get("accessToken").asString();
        forgot(email).andExpect(status().isOk());
        String token = emailedToken("reset-password");

        setPassword("accept-invite", token, "another password").andExpect(status().isBadRequest());
        setPassword("reset-password", token, "short").andExpect(jsonPath("$.data.password").isNotEmpty());
        setPassword("reset-password", token, "é".repeat(40)).andExpect(status().isBadRequest());
        setPassword("reset-password", token, "another password").andExpect(status().isOk());
        setPassword("reset-password", token, "a third password").andExpect(status().isBadRequest());

        send(get(API + "/auth/me"), access, null).andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, "another password").andExpect(status().isOk());
    }

    @Test
    void forgotPasswordNeverRevealsWhetherAnAccountExists() throws Exception {
        forgot("nobody@nowhere.test").andExpect(status().isOk());
        verify(mailSender, after(200).never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void askingAgainReplacesALostInvitation() throws Exception {
        String superToken = superAdmin(3);
        activate(superToken, onboard(superToken).get("id").asString());
        String lost = emailedToken("accept-invite");
        reset(mailSender);
        forgot(adminEmail).andExpect(status().isOk());
        String fresh = emailedToken("accept-invite");

        setPassword("accept-invite", lost, PASSWORD).andExpect(status().isBadRequest());
        setPassword("accept-invite", fresh, PASSWORD).andExpect(status().isOk());
        login(adminEmail, PASSWORD).andExpect(status().isOk());
    }

    /* ---------- Hospitals ---------- */

    @Test
    void codesAndAdminEmailsMustBeUnique() throws Exception {
        String superToken = superAdmin(3);
        activeHospitalAdmin(superToken);

        send(post(API + "/platform/hospitals"), superToken, hospital(code.toLowerCase(), "new%d@x.test".formatted(n)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The code %s is already used by another hospital.".formatted(code)));
        send(post(API + "/platform/hospitals"), superToken, hospital("Z" + code.substring(1), adminEmail))
                .andExpect(status().isConflict());
        send(post(API + "/platform/hospitals"), superToken, hospital("Z" + code.substring(1), "a@x.test", "A@x.test"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Each admin needs a different email."));
    }

    @Test
    void onboardingReportsEachInvalidField() throws Exception {
        var body = new java.util.HashMap<>(hospital("TOOLONG"));
        body.put("name", " ");
        body.put("logo", "javascript:alert(1)");
        send(post(API + "/platform/hospitals"), superAdmin(3), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("Use 2 to 4 letters for the short code."))
                .andExpect(jsonPath("$.data.name").isNotEmpty())
                .andExpect(jsonPath("$.data.logo").isNotEmpty())
                .andExpect(jsonPath("$.data.admins").value("Add at least one hospital admin."));
    }

    @Test
    void editsAreAuditedAndTheCodeIsFixed() throws Exception {
        String superToken = superAdmin(3);
        String id = onboard(superToken).get("id").asString();
        String url = API + "/platform/hospitals/" + id;

        send(patch(url), superToken, Map.of("code", "ZZZ")).andExpect(status().isConflict());
        send(patch(url), superToken, Map.of("city", "  ")).andExpect(status().isBadRequest());
        send(patch(url), superToken, Map.of("city", "Abuja", "phone", "0800", "code", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.city").value("Abuja"))
                .andExpect(jsonPath("$.data.state").value("Lagos"));

        var updates = audit.findByEntityAndEntityIdOrderByAtDesc("Hospital", id).stream()
                .filter(e -> e.getAction().equals("Hospital details updated"))
                .toList();
        assertThat(updates).hasSize(1);
        JsonNode changes = json.readTree(updates.getFirst().getChangesJson());
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).get("from").asString()).isEqualTo("Lagos");
        assertThat(changes.get(0).get("to").asString()).isEqualTo("Abuja");
    }

    @Test
    void statusCanOnlyMoveForwardFromPending() throws Exception {
        String superToken = superAdmin(3);
        String id = onboard(superToken).get("id").asString();
        setStatus(superToken, id, "Suspended").andExpect(status().isConflict());
        setStatus(superToken, id, "Pending").andExpect(status().isBadRequest());
        setStatus(superToken, id, "Nonsense").andExpect(status().isBadRequest());
        setStatus(superToken, "H-999", "Active").andExpect(status().isNotFound());
    }

    @Test
    void listSearchesAndTreatsWildcardsLiterally() throws Exception {
        String superToken = superAdmin(3);
        onboard(superToken);
        String url = API + "/platform/hospitals";
        send(get(url).param("q", code.toLowerCase()).param("status", "Pending"), superToken, null)
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].adminEmail").value(adminEmail))
                .andExpect(jsonPath("$.data.content[0].activatedAt").doesNotExist());
        send(get(url).param("q", code).param("status", "Active"), superToken, null)
                .andExpect(jsonPath("$.data.content", hasSize(0)));
        send(get(url).param("q", "%"), superToken, null).andExpect(jsonPath("$.data.content", hasSize(0)));
        send(get(url).param("status", "Nonsense"), superToken, null).andExpect(status().isBadRequest());
    }

    @Test
    void unknownPathsAreNotServerErrors() throws Exception {
        String superToken = superAdmin(3);
        send(get(API + "/nothing-here"), superToken, null).andExpect(status().isNotFound());
        send(get(API + "/auth/logout"), superToken, null).andExpect(status().isMethodNotAllowed());
    }

    /* ---------- Helpers ---------- */

    private record Active(String id, String staffToken) {}

    private Active activeHospitalAdmin(String superToken) throws Exception {
        String id = onboard(superToken).get("id").asString();
        activate(superToken, id).andExpect(status().isOk());
        setPassword("accept-invite", emailedToken("accept-invite"), PASSWORD).andExpect(status().isOk());
        return new Active(id, data(login(adminEmail, PASSWORD)).get("accessToken").asString());
    }

    private JsonNode onboard(String token) throws Exception {
        return data(send(post(API + "/platform/hospitals"), token, hospital(code, adminEmail))
                .andExpect(status().isCreated()));
    }

    private Map<String, Object> hospital(String code, String... adminEmails) {
        var admins = java.util.Arrays.stream(adminEmails)
                .map(e -> Map.of("name", "Ada Admin", "email", e, "phone", "0800"))
                .toList();
        return Map.ofEntries(
                Map.entry("name", "Hospital " + code), Map.entry("code", code), Map.entry("type", "Clinic"),
                Map.entry("reg", "REG/1"), Map.entry("beds", 10), Map.entry("email", "info@hospital.test"),
                Map.entry("phone", "0800"), Map.entry("address", "1 Road"), Map.entry("city", "Lagos"),
                Map.entry("state", "Lagos"), Map.entry("admins", admins));
    }

    private ResultActions activate(String token, String id) throws Exception {
        return setStatus(token, id, "Active");
    }

    private ResultActions setStatus(String token, String id, String to) throws Exception {
        return send(put(API + "/platform/hospitals/" + id + "/status"), token, Map.of("status", to));
    }

    private ResultActions login(String email, String password) throws Exception {
        return send(post(API + "/auth/login"), null, Map.of("email", email, "password", password));
    }

    private ResultActions refresh(String token) throws Exception {
        return send(post(API + "/auth/refresh"), null, Map.of("refreshToken", token));
    }

    private ResultActions forgot(String email) throws Exception {
        return send(post(API + "/auth/forgot-password"), null, Map.of("email", email));
    }

    private ResultActions setPassword(String path, String token, String password) throws Exception {
        return send(post(API + "/auth/" + path), null, Map.of("token", token, "password", password));
    }

    /** Signs in a new platform admin whose role has this level on hospitals. */
    private String superAdmin(int hospitalsLevel) throws Exception {
        return data(login(saveSuperAdmin(hospitalsLevel), PASSWORD).andExpect(status().isOk()))
                .get("accessToken").asString();
    }

    private String saveSuperAdmin(int hospitalsLevel) {
        int k = ADMINS.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-" + k, "Role " + k, null, false, Map.of(PlatformArea.HOSPITALS, hospitalsLevel)));
        SuperAdmin admin = new SuperAdmin("SA-" + k, "Super " + k, "super%d@tmedical.test".formatted(k), "", role);
        admin.setPassword(passwords.encode(PASSWORD));
        return admins.save(admin).getEmail();
    }

    /** Emails go out in the background, so wait for one. */
    private String emailedToken(String page) {
        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(3000)).send(mail.capture());
        var matcher = Pattern.compile("/" + page + "\\?token=(\\S+)").matcher(mail.getValue().getText());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(request);
    }
}
