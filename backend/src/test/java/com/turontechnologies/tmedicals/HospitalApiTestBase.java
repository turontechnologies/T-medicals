package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.paystack.PaystackClient.Verification;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.platform.entity.PlatformRole;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformRoleRepository;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.repository.RoleRepository;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A fresh, active hospital for each test with its Global Admin signed in, plus helpers to register
 * patients, pay bills and sign in staff with exact permissions.
 */
abstract class HospitalApiTestBase extends ApiTestBase {

    protected static final String API = "/api/v1";
    protected static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger HOSPITALS = new AtomicInteger();
    private static final AtomicInteger PEOPLE = new AtomicInteger(500);

    @Autowired protected MockMvc mvc;
    @Autowired protected JsonMapper json;
    @Autowired protected SuperAdminRepository superAdmins;
    @Autowired protected PlatformRoleRepository platformRoles;
    @Autowired protected RoleRepository roles;
    @Autowired protected StaffRepository staff;
    @Autowired protected AuditEntryRepository audit;
    @Autowired protected PasswordEncoder passwords;
    @Autowired protected BillingService billing;
    @Autowired protected PlatformTransactionManager txManager;

    protected String code;
    protected String hospitalId;
    protected String admin; // Global Admin: every module at level 3
    protected String lastStaffId;

    @BeforeEach
    protected void hospital() throws Exception {
        int n = HOSPITALS.incrementAndGet();
        code = "P" + (char) ('A' + n / 26) + (char) ('A' + n % 26);
        String adminEmail = "padmin%d@hospital.test".formatted(n);
        String superToken = superAdmin();
        hospitalId = data(send(post(API + "/platform/hospitals"), superToken, hospitalBody(code, adminEmail))
                        .andExpect(status().isCreated()))
                .get("id").asString();
        send(put(API + "/platform/hospitals/" + hospitalId + "/status"), superToken, Map.of("status", "Active"))
                .andExpect(status().isOk());
        send(post(API + "/auth/accept-invite"), null, Map.of("token", emailedToken(), "password", PASSWORD))
                .andExpect(status().isOk());
        admin = token(adminEmail);
    }

    protected Map<String, Object> patient(String name, String phone) {
        Map<String, Object> p = new HashMap<>();
        p.put("name", name);
        p.put("sex", "Female");
        p.put("dob", "1990-04-02");
        p.put("phone", phone);
        p.put("allergies", List.of("Penicillin"));
        p.put("nok", Map.of("name", "Chidi Obi", "relationship", "Spouse", "phone", "0802 000 0000"));
        return p;
    }

    protected ResultActions register(String token, Object body) throws Exception {
        return send(post(API + "/patients"), token, body);
    }

    protected String patientId(ResultActions registered) throws Exception {
        return data(registered.andExpect(status().isCreated())).get("patient").get("id").asString();
    }

    /** A patient whose registration fee is paid, so they are Active. */
    protected String paidPatient(String name, String phone) throws Exception {
        JsonNode created = data(register(admin, patient(name, phone)).andExpect(status().isCreated()));
        pay(admin, created.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        return created.get("patient").get("id").asString();
    }

    protected ResultActions pay(String token, String bill, long amount, String method, String reference)
            throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("amount", amount, "method", method));
        if (reference != null) body.put("reference", reference);
        return send(post(API + "/bills/" + bill + "/payments"), token, body);
    }

    protected ResultActions cancel(String token, String bill) throws Exception {
        return send(post(API + "/bills/" + bill + "/cancel"), token, Map.of("reason", "Booked twice"));
    }

    protected List<String> actions(String patientId) {
        return audit.findByHospitalIdAndPatientId(hospitalId, patientId,
                        org.springframework.data.domain.PageRequest.of(0, 100))
                .map(e -> e.getAction())
                .getContent();
    }

    /** A staff member of this hospital with exactly these permissions, signed in. */
    protected String staffToken(Map<Module, Integer> perms) throws Exception {
        return staffToken(perms, Set.of());
    }

    /** As {@link #staffToken(Map)}, in these departments. Its id is {@link #lastStaffId}. */
    protected String staffToken(Map<Module, Integer> perms, Set<Department> departments) throws Exception {
        int k = PEOPLE.incrementAndGet();
        Role role = roles.save(new Role("R-" + code + k, hospitalId, "Role " + k, "", false, perms));
        String email = "staff%d@hospital.test".formatted(k);
        Staff s = new Staff(code + "-ST" + k, hospitalId, "Staff " + k, "Officer", role, departments, email, "0800",
                LocalDate.of(2020, 1, 1));
        s.setPassword(passwords.encode(PASSWORD));
        lastStaffId = staff.save(s).getId();
        return token(email);
    }

    protected String token(String email) throws Exception {
        return data(send(post(API + "/auth/login"), null, Map.of("email", email, "password", PASSWORD))
                        .andExpect(status().isOk()))
                .get("accessToken").asString();
    }

    protected String superAdmin() throws Exception {
        int k = PEOPLE.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-P" + k, "Role P" + k, null, false, Map.of(PlatformArea.HOSPITALS, 3)));
        SuperAdmin a = new SuperAdmin("SA-P" + k, "Super " + k, "psuper%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }

    protected Map<String, Object> hospitalBody(String code, String adminEmail) {
        return Map.ofEntries(
                Map.entry("name", "Hospital " + code), Map.entry("code", code), Map.entry("type", "Clinic"),
                Map.entry("reg", "REG/1"), Map.entry("beds", 10), Map.entry("email", "info@hospital.test"),
                Map.entry("phone", "0800"), Map.entry("address", "1 Road"), Map.entry("city", "Lagos"),
                Map.entry("state", "Lagos"),
                Map.entry("admins", List.of(Map.of("name", "Ada Admin", "email", adminEmail, "phone", "0800"))));
    }

    /** The newest invite link emailed. Other emails still being sent from an earlier test are skipped. */
    protected String emailedToken() {
        Pattern invite = Pattern.compile("/accept-invite\\?token=(\\S+)");
        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        String token = null;
        for (int i = 0; i < 60 && token == null; i++) {
            verify(mailSender, timeout(3000).atLeastOnce()).send(mail.capture());
            for (SimpleMailMessage m : mail.getAllValues()) {
                var found = invite.matcher(m.getText());
                if (found.find()) token = found.group(1);
            }
            if (token == null) sleep(50);
        }
        assertThat(token).as("an invite link was emailed").isNotNull();
        org.mockito.Mockito.clearInvocations(mailSender);
        return token;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    protected ResultActions sendRaw(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    protected JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
    }

    protected ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(request);
    }
}
