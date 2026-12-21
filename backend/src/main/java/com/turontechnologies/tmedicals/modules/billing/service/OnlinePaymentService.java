package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.exception.ApiException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.billing.dto.OnlineInitInput;
import com.turontechnologies.tmedicals.modules.billing.dto.OnlineInitResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentResult;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.OnlinePayment;
import com.turontechnologies.tmedicals.modules.billing.entity.OnlinePaymentStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.paystack.PaystackClient;
import com.turontechnologies.tmedicals.modules.billing.paystack.PaystackClient.Verification;
import com.turontechnologies.tmedicals.modules.billing.repository.BillRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.OnlinePaymentRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.security.CurrentUser;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Paystack checkouts: initialize → popup → verify (contract §9.5). Calls to Paystack are made
 * outside database transactions, so no row lock is held while waiting on the network. Settling a
 * checkout locks its row, so verify, a retry and the webhook record a payment at most once.
 */
@Slf4j
@Service
public class OnlinePaymentService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final BillRepository bills;
    private final OnlinePaymentRepository checkouts;
    private final PaymentTransactionRepository transactions;
    private final PatientLookup patients;
    private final PaystackClient paystack;
    private final PaymentRecorder recorder;
    private final BillingService billing;
    private final CurrentUser currentUser;
    private final HospitalLookup hospitals;
    private final HospitalCalendar calendar;
    private final AppProperties.Paystack config;
    private final TransactionTemplate tx;

    public OnlinePaymentService(
            BillRepository bills, OnlinePaymentRepository checkouts, PaymentTransactionRepository transactions,
            PatientLookup patients, PaystackClient paystack, PaymentRecorder recorder, BillingService billing,
            CurrentUser currentUser, HospitalLookup hospitals, HospitalCalendar calendar, AppProperties props,
            PlatformTransactionManager txManager) {
        this.bills = bills;
        this.checkouts = checkouts;
        this.transactions = transactions;
        this.patients = patients;
        this.paystack = paystack;
        this.recorder = recorder;
        this.billing = billing;
        this.currentUser = currentUser;
        this.hospitals = hospitals;
        this.calendar = calendar;
        this.config = props.paystack();
        this.tx = new TransactionTemplate(txManager);
    }

    /** What verify found. {@code result} is set only when the payment went through. */
    public record Outcome(OnlinePaymentStatus status, PaymentResult result) {}

    public OnlineInitResponse initialize(OnlineInitInput input) {
        requireCanOpenBills();
        if (!config.configured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online payments aren’t set up yet.");
        }
        String hospitalId = currentUser.hospitalId();
        String reference = "TMP-%s-%s".formatted(input.billId(), HexFormat.of().formatHex(randomBytes()));
        OnlinePayment checkout = tx.execute(status -> {
            Bill bill = bills.lockByIdAndHospitalId(input.billId(), hospitalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Bill", input.billId()));
            BillingService.checkPayable(bill, input.amount());
            String email = pickEmail(input.email(), bill.getPatientId());
            return checkouts.save(new OnlinePayment(reference, bill, input.amount(), config.currency(), email,
                    currentUser.actor()));
        });
        String accessCode = paystack.initialize(reference, checkout.getAmount() * 100, checkout.getEmail(),
                checkout.getCurrency());
        var service = bills.findById(checkout.getBillId()).orElseThrow().getService();
        return new OnlineInitResponse(reference, accessCode, config.publicKey(), checkout.getAmount(),
                checkout.getEmail(), "%s bill %s".formatted(service.label(), checkout.getBillId()),
                hospitals.contact(hospitalId).name());
    }

    public Outcome verify(String reference) {
        requireCanOpenBills();
        String hospitalId = currentUser.hospitalId();
        OnlinePayment checkout = checkouts.findById(reference)
                .filter(c -> c.getHospitalId().equals(hospitalId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "We couldn’t find that payment."));
        if (!checkout.isSettled()) settle(reference, paystack.verify(reference));
        return tx.execute(status -> outcome(checkouts.findById(reference).orElseThrow()));
    }

    /** From Paystack's webhook. Paystack is asked again rather than trusting the event body. */
    public void confirmFromWebhook(String reference) {
        OnlinePayment checkout = checkouts.findById(reference).orElse(null);
        if (checkout == null) {
            log.info("Paystack webhook for a reference we didn't start: {}", reference);
            return;
        }
        if (!checkout.isSettled()) settle(reference, paystack.verify(reference));
    }

    private void settle(String reference, Verification v) {
        tx.executeWithoutResult(status -> {
            OnlinePayment checkout = checkouts.lock(reference).orElseThrow();
            if (checkout.isSettled()) return; // a concurrent verify or webhook got here first
            if (v.successful()) {
                if (v.amountKobo() != checkout.getAmount() * 100
                        || !v.currency().equalsIgnoreCase(checkout.getCurrency())) {
                    log.error("Paystack amount mismatch on {}: expected {} {} kobo, got {} {}", reference,
                            checkout.getAmount() * 100, checkout.getCurrency(), v.amountKobo(), v.currency());
                    throw new ConflictException(
                            "Paystack reported a different amount for this payment. Contact T-Medical support.");
                }
                Bill bill = bills.lockById(checkout.getBillId()).orElseThrow();
                PaymentTransaction t = recorder.payment(bill, checkout.getAmount(), PaymentMethod.ONLINE, reference,
                        PaymentRecorder.ONLINE);
                checkout.settle(OnlinePaymentStatus.SUCCESSFUL, t.getId(), calendar.now());
            } else if (v.failed() || !v.found()) {
                Bill bill = bills.lockById(checkout.getBillId()).orElseThrow();
                PaymentTransaction t = recorder.failed(bill, checkout.getAmount(), PaymentMethod.ONLINE, reference,
                        PaymentRecorder.ONLINE);
                checkout.settle(OnlinePaymentStatus.FAILED, t.getId(), calendar.now());
            }
            // anything else: Paystack is still working on it, so leave it Pending
        });
    }

    private Outcome outcome(OnlinePayment checkout) {
        if (checkout.getStatus() != OnlinePaymentStatus.SUCCESSFUL) return new Outcome(checkout.getStatus(), null);
        Bill bill = bills.findById(checkout.getBillId()).orElseThrow();
        PaymentTransaction t = transactions.findById(checkout.getTransactionId()).orElseThrow();
        return new Outcome(OnlinePaymentStatus.SUCCESSFUL, billing.result(bill, t));
    }

    private String pickEmail(String given, String patientId) {
        if (given != null && !given.isBlank()) return given.trim().toLowerCase(Locale.ROOT);
        String onFile = patients.card(patientId).email();
        return onFile.isBlank() ? config.fallbackEmail() : onFile;
    }

    private void requireCanOpenBills() {
        currentUser.hospitalId();
        if (!BillViews.canOpen(currentUser.get())) {
            throw new ForbiddenException("Your role can’t take payments. Ask your hospital admin for access.");
        }
    }

    private static byte[] randomBytes() {
        byte[] b = new byte[4];
        RANDOM.nextBytes(b);
        return b;
    }
}
