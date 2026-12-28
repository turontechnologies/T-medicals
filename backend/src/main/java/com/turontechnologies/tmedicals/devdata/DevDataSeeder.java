package com.turontechnologies.tmedicals.devdata;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.auth.account.Account;
import com.turontechnologies.tmedicals.modules.auth.account.AccountDirectory;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentInput;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundInput;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.consultations.dto.BookInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.CompleteInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.NotesInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.PrescriptionInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.SaveInput;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalAdminInput;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalInput;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import com.turontechnologies.tmedicals.modules.hospital.service.PlatformHospitalService;
import com.turontechnologies.tmedicals.modules.laboratory.dto.ResultInput;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService;
import com.turontechnologies.tmedicals.modules.patients.dto.NokInput;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientInput;
import com.turontechnologies.tmedicals.modules.patients.service.PatientService;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugInput;
import com.turontechnologies.tmedicals.modules.pharmacy.service.DrugService;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserInput;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformUserService;
import com.turontechnologies.tmedicals.modules.roster.dto.ShiftsInput;
import com.turontechnologies.tmedicals.modules.roster.service.RosterService;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffNokInput;
import com.turontechnologies.tmedicals.modules.staff.service.StaffService;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Sample data for local development: one active hospital with a person in every default role, drugs, patients,
 * and visits at every stage (waiting, in progress, sent to the pharmacy and the lab, done), plus a pending refund
 * and this week's roster. Every account gets the same password, so the frontend can sign in as anyone.
 *
 * <p>Dev profile only, and only with {@code DEV_SEED=true}. It does nothing once the sample hospital's admin
 * exists, so restarts are safe. Everything goes through the real services, signed in as the person who would do
 * it, so bills, commission, audit entries and notifications are all real. Never enable it anywhere else: the
 * password is shared and written in the README.
 */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.dev-seed.enabled", havingValue = "true")
@Order(Ordered.LOWEST_PRECEDENCE)
public class DevDataSeeder implements ApplicationRunner {

    static final String SUPER_ADMIN_EMAIL = "superadmin@tmedical.test";
    static final String ADMIN_EMAIL = "admin@harmony.test";
    private static final String SUPER_ADMIN_ROLE = "PR-01";

    private final Environment env;
    private final AccountDirectory accounts;
    private final PasswordEncoder passwords;
    private final PlatformUserService platformUsers;
    private final PlatformHospitalService hospitals;
    private final StaffService staff;
    private final DrugService drugs;
    private final PatientService patients;
    private final BillingService billing;
    private final ConsultationService consultations;
    private final PharmacyTaskService pharmacy;
    private final LabTaskService lab;
    private final RosterService roster;
    private final HospitalCalendar calendar;

    public DevDataSeeder(Environment env, AccountDirectory accounts, PasswordEncoder passwords,
            PlatformUserService platformUsers, PlatformHospitalService hospitals, StaffService staff, DrugService drugs,
            PatientService patients, BillingService billing, ConsultationService consultations,
            PharmacyTaskService pharmacy, LabTaskService lab, RosterService roster, HospitalCalendar calendar) {
        this.env = env;
        this.accounts = accounts;
        this.passwords = passwords;
        this.platformUsers = platformUsers;
        this.hospitals = hospitals;
        this.staff = staff;
        this.drugs = drugs;
        this.patients = patients;
        this.billing = billing;
        this.consultations = consultations;
        this.pharmacy = pharmacy;
        this.lab = lab;
        this.roster = roster;
        this.calendar = calendar;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accounts.findByEmail(ADMIN_EMAIL).isPresent()) {
            log.info("Dev data: already there, nothing to do");
            return;
        }
        String password = env.getProperty("app.dev-seed.password", "tmedical-dev");
        if (password.length() < 8) throw new IllegalStateException("app.dev-seed.password needs at least 8 characters");
        String hash = passwords.encode(password);

        AuthenticatedUser seed = seeder();
        if (accounts.findByEmail(SUPER_ADMIN_EMAIL).isEmpty()) {
            String id = as(seed, () -> platformUsers.create(new PlatformUserInput("Tolu Bakare", SUPER_ADMIN_EMAIL,
                    "0803 100 0000", SUPER_ADMIN_ROLE)).id());
            accounts.of(UserKind.SUPER).setPassword(id, hash);
        }

        String hospitalId = as(seed, () -> {
            String id = hospitals.onboard(new HospitalInput("Harmony Specialist Hospital", "HSH", "Specialist hospital",
                    "RC-1234567", 120, "info@harmony.test", "0803 200 0000", "", "12 Admiralty Way", "Lekki", "Lagos",
                    "NGN", "", List.of(new HospitalAdminInput("Adaeze Okafor", ADMIN_EMAIL, "0803 200 0001",
                            "Medical Director")))).id();
            hospitals.changeStatus(id, HospitalStatus.ACTIVE); // creates the admin's account and the fees
            return id;
        });
        AuthenticatedUser admin = signIn(ADMIN_EMAIL, hash);

        // One person in each default role (DefaultRoles), plus a second doctor.
        String doctor = person(admin, hash, hospitalId, "doctor", "Dr. Emeka Nwosu", "Consultant Physician",
                "emeka@harmony.test", "Male", "MDCN/45219");
        String doctor2 = person(admin, hash, hospitalId, "doctor", "Dr. Funke Adeyemi", "Medical Officer",
                "funke@harmony.test", "Female", "MDCN/51873");
        String reception = person(admin, hash, hospitalId, "reception", "Grace Eze", "Front Desk Officer",
                "grace@harmony.test", "Female", "");
        String pharmacist = person(admin, hash, hospitalId, "pharmacist", "Bola Akinwale", "Pharmacist",
                "bola@harmony.test", "Male", "PCN/22781");
        String scientist = person(admin, hash, hospitalId, "lab", "Ngozi Okeke", "Medical Lab Scientist",
                "ngozi@harmony.test", "Female", "MLSCN/9032");
        String accountant = person(admin, hash, hospitalId, "accounts", "Ibrahim Musa", "Accountant",
                "ibrahim@harmony.test", "Male", "");
        AuthenticatedUser asDoctor = principal(doctor);
        AuthenticatedUser asReception = principal(reception);
        AuthenticatedUser asPharmacist = principal(pharmacist);
        AuthenticatedUser asLab = principal(scientist);
        AuthenticatedUser asAccountant = principal(accountant);

        LocalDate far = calendar.today().plusYears(2);
        Map<String, String> drug = new LinkedHashMap<>();
        as(admin, () -> {
            drug.put("amoxicillin", drugs.create(new DrugInput("Amoxicillin 500 mg", "Antibiotics", "capsule", 200L, 600, 50, far)).id());
            drug.put("paracetamol", drugs.create(new DrugInput("Paracetamol 500 mg", "Analgesics", "tablet", 20L, 2000, 200, far)).id());
            drug.put("artemether", drugs.create(new DrugInput("Artemether/Lumefantrine 80/480", "Antimalarials", "tablet", 350L, 300, 40, far)).id());
            drug.put("ibuprofen", drugs.create(new DrugInput("Ibuprofen 400 mg", "Analgesics", "tablet", 30L, 25, 50, far)).id()); // low stock
            drug.put("metformin", drugs.create(new DrugInput("Metformin 500 mg", "Antidiabetics", "tablet", 40L, 0, 60, far)).id()); // out of stock
            drug.put("ors", drugs.create(new DrugInput("Oral Rehydration Salts", "Electrolytes", "sachet", 150L, 120, 30,
                    calendar.today().plusDays(20))).id()); // expiring soon
            return null;
        });

        // Patients: the first five pay their registration fee, the last one is left Pending payment.
        List<String> pts = new ArrayList<>();
        pts.add(patient(asReception, "Amaka Obi", "Female", LocalDate.of(1991, 3, 14), "0803 300 0001", List.of("Penicillin"), true));
        pts.add(patient(asReception, "Chinedu Okonkwo", "Male", LocalDate.of(1984, 11, 2), "0803 300 0002", List.of(), true));
        pts.add(patient(asReception, "Halima Bello", "Female", LocalDate.of(1998, 7, 21), "0803 300 0003", List.of(), true));
        pts.add(patient(asReception, "Segun Adebayo", "Male", LocalDate.of(1976, 1, 9), "0803 300 0004", List.of("Sulfa drugs"), true));
        pts.add(patient(asReception, "Ifeoma Nnaji", "Female", LocalDate.of(2015, 5, 30), "0803 300 0005", List.of(), true));
        pts.add(patient(asReception, "Musa Danjuma", "Male", LocalDate.of(1969, 9, 17), "0803 300 0006", List.of(), false));

        // 1. Amaka: seen, prescription dispensed, lab results in, and a refund waiting for approval.
        String c1 = visit(asReception, pts.get(0), doctor, true);
        as(asDoctor, () -> consultations.start(c1));
        var done1 = as(asDoctor, () -> consultations.complete(c1, new CompleteInput(
                notes("Fever and joint pains for 3 days", "Malaria", "Start ACT; review in a week"),
                List.of(rx(drug.get("artemether"), 24, "4 tablets", "Twice daily", "3 days"),
                        rx(drug.get("paracetamol"), 18, "1 g", "Three times daily", "3 days")),
                List.of("mp", "fbc"), "Fever 39°C. Rule out malaria.")));
        pay(asReception, done1.pharmacyTask().billId(), PaymentMethod.POS, "POS-118204");
        as(asPharmacist, () -> pharmacy.dispense(done1.pharmacyTask().id(), Map.of("0", 24, "1", 18)));
        pay(asReception, done1.labTask().billId(), PaymentMethod.CASH, "");
        String lab1 = done1.labTask().id();
        as(asLab, () -> lab.start(lab1));
        as(asLab, () -> lab.enterResult(lab1, 0, new ResultInput("Seen (++)", "High", "P. falciparum", null, null)));
        as(asLab, () -> lab.enterResult(lab1, 1, new ResultInput("WBC 11.2, Hb 11.8", "Normal", "", null, null)));
        as(asLab, () -> lab.complete(lab1));
        String c1Bill = done1.consultation().billId();
        as(asAccountant, () -> billing.requestRefund(c1Bill, new RefundInput(1000L, "Returning patient: consultation fee discounted")));

        // 2. Chinedu: seen; prescription waiting for payment, blood sugar test paid and ready for the lab.
        String c2 = visit(asReception, pts.get(1), doctor2, true);
        as(principal(doctor2), () -> consultations.start(c2));
        var done2 = as(principal(doctor2), () -> consultations.complete(c2, new CompleteInput(
                notes("Sore throat and cough", "Acute tonsillitis", "Antibiotics, plenty of fluids"),
                List.of(rx(drug.get("amoxicillin"), 21, "500 mg", "Three times daily", "7 days")), List.of("rbs"),
                "Known diabetic, check sugar.")));
        pay(asReception, done2.labTask().billId(), PaymentMethod.BANK_TRANSFER, "TRF-55021");

        // 3. Halima: with the doctor now, notes saved as a draft.
        String c3 = visit(asReception, pts.get(2), doctor, true);
        as(asDoctor, () -> consultations.start(c3));
        as(asDoctor, () -> consultations.save(c3, new SaveInput(Map.of("bp", "118/76", "temp", 36.8, "pulse", 78),
                "Headaches for two weeks", "", "", null, null, null, null)));

        // 4. Segun: paid and waiting in the queue. 5. Ifeoma: booked, not paid yet.
        visit(asReception, pts.get(3), null, true);
        visit(asReception, pts.get(4), doctor2, false);

        // This week's roster for everyone, from today.
        LocalDate today = calendar.today();
        List<ShiftsInput.Line> lines = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            String date = today.plusDays(d).toString();
            lines.add(new ShiftsInput.Line(date, doctor, "07:00", "15:00", null));
            lines.add(new ShiftsInput.Line(date, doctor2, d % 2 == 0 ? "15:00" : "23:00", d % 2 == 0 ? "23:00" : "07:00", null));
            lines.add(new ShiftsInput.Line(date, reception, "07:00", "15:00", null));
            lines.add(new ShiftsInput.Line(date, pharmacist, "07:00", "15:00", null));
            lines.add(new ShiftsInput.Line(date, scientist, "15:00", "23:00", null));
            if (d < 5) lines.add(new ShiftsInput.Line(date, accountant, "07:00", "15:00", null));
        }
        as(admin, () -> roster.set(new ShiftsInput(lines)));

        log.info("Dev data: Harmony Specialist Hospital ({}) is ready. Sign in as {} or {} (and the staff in the "
                + "README) with the dev password.", hospitalId, SUPER_ADMIN_EMAIL, ADMIN_EMAIL);
    }

    /* ---------- Helpers ---------- */

    /** A Super Admin with full platform access who exists only while seeding, to create the real one. */
    private static AuthenticatedUser seeder() {
        Map<String, Integer> perms = new LinkedHashMap<>();
        perms.put(PlatformArea.DASHBOARD.label(), 1);
        perms.put(PlatformArea.HOSPITALS.label(), 3);
        perms.put(PlatformArea.PATIENTS.label(), 1);
        perms.put(PlatformArea.FINANCE.label(), 3);
        perms.put(PlatformArea.SETTINGS.label(), 3);
        return new AuthenticatedUser("SA-SEED", UserKind.SUPER, null, "Dev data", "Super Admin", perms, null, true);
    }

    private AuthenticatedUser signIn(String email, String hash) {
        Account a = accounts.findByEmail(email).orElseThrow();
        accounts.of(a.kind()).setPassword(a.id(), hash);
        return accounts.of(a.kind()).principal(a.id(), null);
    }

    private AuthenticatedUser principal(String staffId) {
        return accounts.of(UserKind.STAFF).principal(staffId, null);
    }

    private String person(AuthenticatedUser admin, String hash, String hospitalId, String role, String name,
            String title, String email, String sex, String licence) {
        String id = as(admin, () -> staff.create(new StaffInput(name, title, email, "0803 400 " + (1000 + email.length()),
                sex, LocalDate.of(1988, 6, 1), calendar.today().minusYears(2), licence, "Lekki, Lagos", "",
                hospitalId + "-" + role, new StaffNokInput("Next of kin of " + name, "Spouse", "0803 500 0000", null,
                        null))).staff().id());
        accounts.of(UserKind.STAFF).setPassword(id, hash);
        return id;
    }

    private String patient(AuthenticatedUser by, String name, String sex, LocalDate dob, String phone,
            List<String> allergies, boolean payFee) {
        var r = as(by, () -> patients.register(new PatientInput(name, sex, dob, phone, null, "Lekki, Lagos", "", "O+",
                "AA", allergies, List.of(), List.of(), null, new NokInput("Chidi Obi", "Spouse", "0802 000 0000", null, null))));
        if (payFee) pay(by, r.bill().id(), PaymentMethod.CASH, "");
        return r.patient().id();
    }

    /** Books a General consultation, and pays for it when asked. */
    private String visit(AuthenticatedUser by, String patientId, String doctorId, boolean paid) {
        var b = as(by, () -> consultations.book(new BookInput(patientId, "general", doctorId)));
        if (paid) pay(by, b.bill().id(), PaymentMethod.CASH, "");
        return b.consultation().id();
    }

    private void pay(AuthenticatedUser by, String billId, PaymentMethod method, String reference) {
        as(by, () -> {
            BillResponse bill = billing.get(billId);
            return billing.payOffline(billId, new PaymentInput(bill.totals().balance(), method, reference));
        });
    }

    private static NotesInput notes(String complaint, String diagnosis, String plan) {
        return new NotesInput(Map.of("bp", "124/82", "temp", 38.9, "pulse", 96, "weight", 68), complaint, "", "",
                diagnosis, plan, null);
    }

    private static PrescriptionInput rx(String drugId, int qty, String dose, String freq, String duration) {
        return new PrescriptionInput(drugId, qty, dose, freq, duration);
    }

    /** Runs one step signed in as {@code user}, as a request from them would. */
    private static <T> T as(AuthenticatedUser user, Supplier<T> step) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            return step.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
