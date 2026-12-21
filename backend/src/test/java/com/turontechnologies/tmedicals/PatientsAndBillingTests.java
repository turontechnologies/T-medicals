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

/** Patients (contract §5) and bills, payments, refunds and Paystack (§9), driven over HTTP. */
class PatientsAndBillingTests extends ApiTestBase {

    private static final String API = "/api/v1";
    private static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger HOSPITALS = new AtomicInteger();
    private static final AtomicInteger PEOPLE = new AtomicInteger(500);

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired SuperAdminRepository superAdmins;
    @Autowired PlatformRoleRepository platformRoles;
    @Autowired RoleRepository roles;
    @Autowired StaffRepository staff;
    @Autowired AuditEntryRepository audit;
    @Autowired PasswordEncoder passwords;
    @Autowired BillingService billing;
    @Autowired PlatformTransactionManager txManager;

    private String code;
    private String hospitalId;
    private String admin; // Global Admin: every module at level 3

    @BeforeEach
    void hospital() throws Exception {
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

    /* ---------- Registering patients ---------- */

    @Test
    void registeringAPatientRaisesTheRegistrationBill() throws Exception {
        JsonNode created = data(register(admin, patient("Amaka Obi", "0803 123 4567"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.patient.id").value(code + "-000001"))
                .andExpect(jsonPath("$.data.patient.status").value("Pending payment"))
                .andExpect(jsonPath("$.data.patient.age").isNumber())
                .andExpect(jsonPath("$.data.patient.hmo").isEmpty())
                .andExpect(jsonPath("$.data.patient.nok.name").value("Chidi Obi"))
                .andExpect(jsonPath("$.data.patient.allergies[0]").value("Penicillin"))
                .andExpect(jsonPath("$.data.patient.conditions", hasSize(0)))
                .andExpect(jsonPath("$.data.bill.service").value("Registration"))
                .andExpect(jsonPath("$.data.bill.lines[0].desc").value("Patient registration"))
                .andExpect(jsonPath("$.data.bill.totals.total").value(2000))
                .andExpect(jsonPath("$.data.bill.totals.status").value("Unpaid"))
                .andExpect(jsonPath("$.data.bill.partialAllowed").value(false))
                .andExpect(jsonPath("$.data.bill.refund").isEmpty())
                .andExpect(jsonPath("$.data.bill.can.payOffline").value(true)));
        String id = created.get("patient").get("id").asString();
        assertThat(created.get("patient").get("registrationBillId").asString())
                .isEqualTo(created.get("bill").get("id").asString());

        send(get(API + "/patients?q=amaka"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].registrationBalance").value(2000));
        send(get(API + "/patients?q=0803123"), admin, null).andExpect(jsonPath("$.data.content", hasSize(1)));
        send(get(API + "/patients?status=Active"), admin, null).andExpect(jsonPath("$.data.content", hasSize(0)));
        send(get(API + "/patients/" + id), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.can.edit").value(true))
                .andExpect(jsonPath("$.data.can.book").value(false));

        assertThat(actions(id)).contains("Patient registered", "Bill created");
    }

    @Test
    void registrationIsValidatedAndDuplicatesRefused() throws Exception {
        register(admin, Map.of("dob", LocalDate.now().plusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Check the highlighted fields."))
                .andExpect(jsonPath("$.data.name").value("Enter the patient’s name."))
                .andExpect(jsonPath("$.data.sex").value("Choose sex."))
                .andExpect(jsonPath("$.data.dob").value("Enter a date of birth in the past."))
                .andExpect(jsonPath("$.data.phone").value("Enter a phone number."));
        var tooBig = patient("Big Photo", "0801 000 0000");
        tooBig.put("photo", "data:image/jpeg;base64," + "A".repeat(3_000_000));
        register(admin, tooBig)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.photo").value("Use a photo under 2 MB."));

        String id = patientId(register(admin, patient("Bola Ade", "0802 555 0000")));
        register(admin, patient("bola ade", "0802-555-0000"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("A patient with this phone number and name is already registered (%s).".formatted(id)));
    }

    @Test
    void staffNeedTheRightPermissions() throws Exception {
        String viewer = staffToken(Map.of(Module.PATIENTS, 1));
        register(viewer, patient("No Access", "0809 000 0001"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("Your role can’t register patients. Ask your hospital admin for access."));
        send(get(API + "/patients"), viewer, null).andExpect(status().isOk());
        send(get(API + "/bills"), viewer, null).andExpect(status().isForbidden());
    }

    @Test
    void anotherHospitalsPatientIsNotFound() throws Exception {
        String id = patientId(register(admin, patient("Private Person", "0807 111 2222")));
        String mine = admin;
        hospital(); // a second hospital, with its own admin
        send(get(API + "/patients/" + id), admin, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Patient not found."));
        send(get(API + "/patients/" + id), mine, null).andExpect(status().isOk());
    }

    /* ---------- Editing and suspending ---------- */

    @Test
    void patchChangesOnlyWhatIsSentAndNullClears() throws Exception {
        var body = patient("Chika Eze", "0805 000 1111");
        body.put("hmo", Map.of("provider", "AXA Mansard", "number", "AXA-1"));
        body.put("blood", "O+");
        String id = patientId(register(admin, body));

        // raw JSON: the app's mapper leaves nulls out, and this test is about sending one
        sendRaw(patch(API + "/patients/" + id), admin, "{\"hmo\": null, \"address\": \"2 New Road\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hmo").isEmpty())
                .andExpect(jsonPath("$.data.blood").value("O+"))
                .andExpect(jsonPath("$.data.address").value("2 New Road"))
                .andExpect(jsonPath("$.data.name").value("Chika Eze"));
        assertThat(actions(id)).contains("Patient updated");
        sendRaw(patch(API + "/patients/" + id), admin, "{\"name\": null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.name").value("Enter the patient’s name."));

        String clerk = staffToken(Map.of(Module.PATIENTS, 2));
        send(patch(API + "/patients/" + id), clerk, Map.of("address", "x")).andExpect(status().isForbidden());
    }

    @Test
    void suspendingNeedsAReasonAndUnpaidPatientsCantBeActivated() throws Exception {
        String id = patientId(register(admin, patient("Dayo Musa", "0806 000 2222")));
        send(put(API + "/patients/" + id + "/status"), admin, Map.of("status", "Active"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Finish this patient’s registration payment first."));
        send(put(API + "/patients/" + id + "/status"), admin, Map.of("status", "Suspended"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reason").value("Give a reason."));
        send(put(API + "/patients/" + id + "/status"), admin, Map.of("status", "Suspended", "reason", "Duplicate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Suspended"))
                .andExpect(jsonPath("$.data.suspendedReason").value("Duplicate"));
        send(put(API + "/patients/" + id + "/status"), admin, Map.of("status", "Active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("Pending payment")); // never paid
    }

    /* ---------- Offline payments ---------- */

    @Test
    void payingTheRegistrationFeeActivatesThePatient() throws Exception {
        JsonNode created = data(register(admin, patient("Efe Okon", "0808 000 3333")));
        String id = created.get("patient").get("id").asString();
        String bill = created.get("bill").get("id").asString();

        pay(admin, bill, 1000, "Cash", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Registration bills must be paid in full."));
        pay(admin, bill, 5000, "Cash", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("That’s more than the ₦2,000 still owed."));
        pay(admin, bill, 2000, "Bank transfer", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.reference").value("Add the reference so Finance can match this payment."));
        pay(admin, bill, 2000, "Online", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Online payments are only recorded after the provider confirms them."));

        pay(admin, bill, 2000, "POS", "POS-7781")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bill.totals.status").value("Fully Paid"))
                .andExpect(jsonPath("$.data.bill.totals.balance").value(0))
                .andExpect(jsonPath("$.data.bill.transactions", hasSize(1)))
                .andExpect(jsonPath("$.data.transaction.id", startsWith("TX-")))
                .andExpect(jsonPath("$.data.transaction.method").value("POS"))
                .andExpect(jsonPath("$.data.transaction.patientName").value("Efe Okon"))
                .andExpect(jsonPath("$.data.transaction.platformFee").doesNotExist())
                .andExpect(jsonPath("$.data.receipt.hospital.name").value("Hospital " + code))
                .andExpect(jsonPath("$.data.receipt.balanceAfter").value(0))
                .andExpect(jsonPath("$.data.receipt.reference").value("POS-7781"));

        send(get(API + "/patients/" + id), admin, null)
                .andExpect(jsonPath("$.data.patient.status").value("Active"))
                .andExpect(jsonPath("$.data.patient.registeredAt").isNotEmpty())
                .andExpect(jsonPath("$.data.can.book").value(true));
        pay(admin, bill, 2000, "Cash", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill is already paid."));
        assertThat(actions(id)).contains("Payment recorded", "Registration completed");

        send(get(API + "/patients/" + id + "/activity"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].action", hasItem("Registration completed")));
        send(get(API + "/patients/" + id + "/bills"), admin, null)
                .andExpect(jsonPath("$.data.content[0].totals.status").value("Fully Paid"));
        send(get(API + "/patients/" + id + "/history"), admin, null)
                .andExpect(jsonPath("$.data[0].kind").value("registration"));
    }

    @Test
    void partialPaymentsOnlyForPharmacyAndLab() throws Exception {
        String id = paidPatient("Funke Bello", "0809 000 4444");
        String bill = pharmacyBill(id, 3000, 2000);

        pay(admin, bill, 1500, "Cash", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bill.totals.status").value("Partially Paid"))
                .andExpect(jsonPath("$.data.bill.totals.balance").value(3500))
                .andExpect(jsonPath("$.data.receipt.balanceAfter").value(3500));
        send(get(API + "/bills?status=Partially Paid"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(bill)));
        send(get(API + "/bills?status=Fully Paid&service=Pharmacy"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(bill))));
        send(get(API + "/bills?q=funke"), admin, null).andExpect(jsonPath("$.data.content", hasSize(2)));
    }

    @Test
    void theReceiptIsEmailedWhenThePatientHasAnEmail() throws Exception {
        var body = patient("Gbenga Obi", "0810 000 5555");
        body.put("email", "gbenga@patient.test");
        String bill = data(register(admin, body)).get("bill").get("id").asString();
        pay(admin, bill, 2000, "Cash", null).andExpect(status().isOk());
        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(3000)).send(mail.capture());
        assertThat(mail.getValue().getTo()).containsExactly("gbenga@patient.test");
        assertThat(mail.getValue().getText()).contains("₦2,000", bill, "Balance left: ₦0");
    }

    /* ---------- Refunds and cancelling ---------- */

    @Test
    void refundsNeedASecondFinanceManager() throws Exception {
        String id = paidPatient("Hauwa Sani", "0811 000 6666");
        String bill = registrationBill(id);
        String manager = staffToken(Map.of(Module.FINANCE, 3));

        refund(admin, bill, 3000, "Too much")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can refund at most ₦2,000."));
        refund(admin, bill, 1500, "Charged twice")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refund.status").value("Requested"))
                .andExpect(jsonPath("$.data.can.decideRefund").value(false));
        refund(admin, bill, 100, "Again")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill already has a refund waiting for approval."));
        send(get(API + "/bills?status=Refund requested"), admin, null)
                .andExpect(jsonPath("$.data.content[*].id", hasItem(bill)));

        decide(admin, bill, true, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can’t approve your own refund request."));
        decide(manager, bill, false, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.note").value("Give a reason for rejecting."));
        decide(manager, bill, true, "OK")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bill.refund.status").value("Approved"))
                .andExpect(jsonPath("$.data.bill.totals.refunded").value(1500))
                .andExpect(jsonPath("$.data.bill.totals.net").value(500))
                .andExpect(jsonPath("$.data.bill.totals.status").value("Partially Paid"))
                .andExpect(jsonPath("$.data.transaction.type").value("Refund"))
                .andExpect(jsonPath("$.data.transaction.method").value("Cash"));
        decide(manager, bill, true, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("There’s no refund waiting on this bill."));
        assertThat(actions(id)).contains("Refund requested", "Refund approved");

        send(get(API + "/transactions/export?billId=" + bill), admin, null)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(",Refund," + bill + ",Hauwa Sani,Registration,-1500,Cash,")));
    }

    @Test
    void onlyUnpaidNonRegistrationBillsCanBeCancelled() throws Exception {
        String id = paidPatient("Ike Nnaji", "0812 000 7777");
        cancel(admin, registrationBill(id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Registration bills can’t be cancelled. Suspend the patient instead."));

        String paid = pharmacyBill(id, 1000);
        pay(admin, paid, 500, "Cash", null).andExpect(status().isOk());
        cancel(admin, paid)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill has payments. Refund them instead of cancelling."));

        String unpaid = pharmacyBill(id, 1000);
        String cashier = staffToken(Map.of(Module.FINANCE, 2));
        cancel(cashier, unpaid).andExpect(status().isForbidden());
        cancel(admin, unpaid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totals.status").value("Cancelled"))
                .andExpect(jsonPath("$.data.cancelled.reason").value("Booked twice"));
        cancel(admin, unpaid)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill is already cancelled."));
        pay(admin, unpaid, 1000, "Cash", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill was cancelled."));
    }

    @Test
    void billsExportAsCsv() throws Exception {
        paidPatient("Jide Coker", "0813 000 8888");
        send(get(API + "/bills/export?status=Fully Paid"), admin, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", startsWith("attachment")))
                .andExpect(content().string(startsWith("\uFEFFBill reference,Patient,Patient ID,Service,Amount billed,"
                        + "Amount paid,Balance,Status,Date created\r\n")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(",Jide Coker,")));
    }

    /* ---------- Online payments ---------- */

    @Test
    void anOnlinePaymentIsRecordedOnceAfterPaystackConfirmsIt() throws Exception {
        String bill = data(register(admin, patient("Kemi Ade", "0814 000 9999"))).get("bill").get("id").asString();
        when(paystack.initialize(anyString(), eq(200_000L), anyString(), eq("NGN"))).thenReturn("acc_123");

        JsonNode init = data(send(post(API + "/payments/online/initialize"), admin,
                        Map.of("billId", bill, "amount", 2000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessCode").value("acc_123"))
                .andExpect(jsonPath("$.data.publicKey").value("pk_test_tmedicals_fake"))
                .andExpect(jsonPath("$.data.email").value("payments@tmedical.ng"))
                .andExpect(jsonPath("$.data.label").value("Registration bill " + bill)));
        String reference = init.get("reference").asString();
        assertThat(reference).startsWith("TMP-" + bill + "-");

        when(paystack.verify(reference)).thenReturn(new Verification(true, "ongoing", 200_000, "NGN"));
        verifyOnline(reference)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("Pending"));

        when(paystack.verify(reference)).thenReturn(new Verification(true, "success", 200_000, "NGN"));
        String tx = data(verifyOnline(reference)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.bill.totals.status").value("Fully Paid"))
                        .andExpect(jsonPath("$.data.transaction.method").value("Online"))
                        .andExpect(jsonPath("$.data.transaction.recordedBy.name").value("Online (verified)")))
                .get("transaction").get("id").asString();
        verifyOnline(reference)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transaction.id").value(tx))
                .andExpect(jsonPath("$.data.bill.transactions", hasSize(1)));
        verify(paystack, times(2)).verify(reference);

        send(post(API + "/payments/online/initialize"), admin, Map.of("billId", bill, "amount", 2000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This bill is already paid."));
    }

    @Test
    void aFailedOnlinePaymentIsKeptButMovesNoMoney() throws Exception {
        String bill = data(register(admin, patient("Lara Ige", "0815 000 1010"))).get("bill").get("id").asString();
        when(paystack.initialize(anyString(), anyLong(), anyString(), anyString())).thenReturn("acc_9");
        String reference = data(send(post(API + "/payments/online/initialize"), admin,
                        Map.of("billId", bill, "amount", 2000, "email", "Lara@Example.test")))
                .get("reference").asString();
        when(paystack.verify(reference)).thenReturn(new Verification(true, "failed", 200_000, "NGN"));

        verifyOnline(reference)
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.message").value("The payment didn’t go through. No money was taken."));
        send(get(API + "/bills/" + bill), admin, null)
                .andExpect(jsonPath("$.data.totals.status").value("Failed"))
                .andExpect(jsonPath("$.data.totals.paid").value(0))
                .andExpect(jsonPath("$.data.transactions[0].status").value("Failed"));
        verifyOnline("TMP-nope").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("We couldn’t find that payment."));
    }

    @Test
    void paystacksWebhookMustBeSigned() throws Exception {
        String bill = data(register(admin, patient("Musa Bello", "0816 000 1111"))).get("bill").get("id").asString();
        when(paystack.initialize(anyString(), anyLong(), anyString(), anyString())).thenReturn("acc_w");
        String reference = data(send(post(API + "/payments/online/initialize"), admin,
                        Map.of("billId", bill, "amount", 2000)))
                .get("reference").asString();
        when(paystack.verify(reference)).thenReturn(new Verification(true, "success", 200_000, "NGN"));
        byte[] body = json.writeValueAsBytes(Map.of("event", "charge.success", "data", Map.of("reference", reference)));

        mvc.perform(post(API + "/payments/paystack/webhook").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("x-paystack-signature", "0".repeat(128)))
                .andExpect(status().isUnauthorized());
        send(get(API + "/bills/" + bill), admin, null).andExpect(jsonPath("$.data.totals.paid").value(0));

        mvc.perform(post(API + "/payments/paystack/webhook").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("x-paystack-signature", sign(body)))
                .andExpect(status().isOk());
        send(get(API + "/bills/" + bill), admin, null)
                .andExpect(jsonPath("$.data.totals.status").value("Fully Paid"))
                .andExpect(jsonPath("$.data.transactions[0].recordedBy.name").value("Online (verified)"));
    }

    /* ---------- Helpers ---------- */

    private Map<String, Object> patient(String name, String phone) {
        Map<String, Object> p = new HashMap<>();
        p.put("name", name);
        p.put("sex", "Female");
        p.put("dob", "1990-04-02");
        p.put("phone", phone);
        p.put("allergies", List.of("Penicillin"));
        p.put("nok", Map.of("name", "Chidi Obi", "relationship", "Spouse", "phone", "0802 000 0000"));
        return p;
    }

    private ResultActions register(String token, Object body) throws Exception {
        return send(post(API + "/patients"), token, body);
    }

    private String patientId(ResultActions registered) throws Exception {
        return data(registered.andExpect(status().isCreated())).get("patient").get("id").asString();
    }

    /** A patient whose registration fee is paid, so they are Active. */
    private String paidPatient(String name, String phone) throws Exception {
        JsonNode created = data(register(admin, patient(name, phone)).andExpect(status().isCreated()));
        pay(admin, created.get("bill").get("id").asString(), 2000, "Cash", null).andExpect(status().isOk());
        return created.get("patient").get("id").asString();
    }

    private String registrationBill(String patientId) throws Exception {
        return data(send(get(API + "/patients/" + patientId), admin, null)).get("patient").get("registrationBillId")
                .asString();
    }

    /** Pharmacy bills are raised by the pharmacy module, which isn't built yet, so make one directly. */
    private String pharmacyBill(String patientId, long... prices) {
        List<BillLine> lines = java.util.Arrays.stream(prices).mapToObj(p -> BillLine.of("Drug " + p, 1, p)).toList();
        return new TransactionTemplate(txManager).execute(s -> billing
                .create(hospitalId, patientId, BillService.PHARMACY, RefType.PHARMACY, "PH-TEST", lines)
                .getId());
    }

    private ResultActions pay(String token, String bill, long amount, String method, String reference)
            throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("amount", amount, "method", method));
        if (reference != null) body.put("reference", reference);
        return send(post(API + "/bills/" + bill + "/payments"), token, body);
    }

    private ResultActions refund(String token, String bill, long amount, String reason) throws Exception {
        return send(post(API + "/bills/" + bill + "/refund"), token, Map.of("amount", amount, "reason", reason));
    }

    private ResultActions decide(String token, String bill, boolean approve, String note) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("approve", approve));
        if (note != null) body.put("note", note);
        return send(post(API + "/bills/" + bill + "/refund/decision"), token, body);
    }

    private ResultActions cancel(String token, String bill) throws Exception {
        return send(post(API + "/bills/" + bill + "/cancel"), token, Map.of("reason", "Booked twice"));
    }

    private ResultActions verifyOnline(String reference) throws Exception {
        return send(post(API + "/payments/online/verify"), admin, Map.of("reference", reference));
    }

    private List<String> actions(String patientId) {
        return audit.findByHospitalIdAndPatientId(hospitalId, patientId,
                        org.springframework.data.domain.PageRequest.of(0, 100))
                .map(e -> e.getAction())
                .getContent();
    }

    private String sign(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("sk_test_tmedicals_fake".getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(body));
    }

    /** A staff member of this hospital with exactly these permissions, signed in. */
    private String staffToken(Map<Module, Integer> perms) throws Exception {
        int k = PEOPLE.incrementAndGet();
        Role role = roles.save(new Role("R-" + code + k, hospitalId, "Role " + k, "", false, perms));
        String email = "staff%d@hospital.test".formatted(k);
        Staff s = new Staff(code + "-ST" + k, hospitalId, "Staff " + k, "Officer", role, Set.of(), email, "0800",
                LocalDate.of(2020, 1, 1));
        s.setPassword(passwords.encode(PASSWORD));
        staff.save(s);
        return token(email);
    }

    private String token(String email) throws Exception {
        return data(send(post(API + "/auth/login"), null, Map.of("email", email, "password", PASSWORD))
                        .andExpect(status().isOk()))
                .get("accessToken").asString();
    }

    private String superAdmin() throws Exception {
        int k = PEOPLE.incrementAndGet();
        PlatformRole role = platformRoles.save(
                new PlatformRole("PR-P" + k, "Role P" + k, null, false, Map.of(PlatformArea.HOSPITALS, 3)));
        SuperAdmin a = new SuperAdmin("SA-P" + k, "Super " + k, "psuper%d@tmedical.test".formatted(k), "", role);
        a.setPassword(passwords.encode(PASSWORD));
        return token(superAdmins.save(a).getEmail());
    }

    private Map<String, Object> hospitalBody(String code, String adminEmail) {
        return Map.ofEntries(
                Map.entry("name", "Hospital " + code), Map.entry("code", code), Map.entry("type", "Clinic"),
                Map.entry("reg", "REG/1"), Map.entry("beds", 10), Map.entry("email", "info@hospital.test"),
                Map.entry("phone", "0800"), Map.entry("address", "1 Road"), Map.entry("city", "Lagos"),
                Map.entry("state", "Lagos"),
                Map.entry("admins", List.of(Map.of("name", "Ada Admin", "email", adminEmail, "phone", "0800"))));
    }

    private String emailedToken() {
        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(3000)).send(mail.capture());
        var m = Pattern.compile("/accept-invite\\?token=(\\S+)").matcher(mail.getValue().getText());
        assertThat(m.find()).isTrue();
        org.mockito.Mockito.clearInvocations(mailSender);
        return m.group(1);
    }

    private ResultActions sendRaw(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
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
