package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.dto.Receipt;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.mail.service.MailService;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.platform.service.CommissionService;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place transactions are written. The caller has already locked the bill and checked the
 * rules. Writes the transaction, updates the bill's sums, audits it, and, when the bill has just
 * become fully paid, tells the rest of the system.
 */
@Component
@RequiredArgsConstructor
public class PaymentRecorder {

    /** Shown as "recorded by" on online payments, which Paystack confirmed rather than a person. */
    public static final ActorRef ONLINE = new ActorRef("online", "Online (verified)", "");

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.UK);

    private final PaymentTransactionRepository transactions;
    private final IdGenerator ids;
    private final CommissionService commission;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final HospitalCalendar calendar;
    private final MailService mail;
    private final PatientLookup patients;
    private final BillViews views;

    @Transactional(propagation = Propagation.MANDATORY)
    public PaymentTransaction payment(Bill bill, long amount, PaymentMethod method, String reference, ActorRef by) {
        boolean wasPaid = bill.totals().status() == BillStatus.FULLY_PAID;
        PaymentTransaction tx = write(bill, TransactionType.PAYMENT, amount, method, reference,
                TransactionStatus.SUCCESSFUL, by, commission.platformFee(amount, TransactionType.PAYMENT, method));
        audit.recordForPatientAs(by, bill.getHospitalId(), bill.getPatientId(), "Payment recorded", "Bill",
                bill.getId(), List.of(new FieldChange(method.label() + " payment", null, amount)));
        if (!wasPaid && bill.totals().status() == BillStatus.FULLY_PAID) {
            events.publishEvent(new BillFullyPaid(bill.getId(), bill.getHospitalId(), bill.getPatientId(),
                    bill.getService(), bill.getRefType(), bill.getRefId(), tx.getAt()));
        }
        emailReceipt(bill, tx);
        return tx;
    }

    /**
     * Money paid back. Refunds are made in cash at the counter, but the commission handed back follows how the bill
     * was paid (see {@link CommissionService#refundFee}).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PaymentTransaction refund(Bill bill, long amount, ActorRef by) {
        long onlinePaid = transactions.sumOnBill(bill.getId(), TransactionStatus.SUCCESSFUL, TransactionType.PAYMENT,
                PaymentMethod.ONLINE);
        long feeHeld = transactions.feeOnBill(bill.getId(), TransactionStatus.SUCCESSFUL);
        long fee = commission.refundFee(amount, bill.getPaid(), onlinePaid, feeHeld);
        return write(bill, TransactionType.REFUND, amount, PaymentMethod.CASH, "", TransactionStatus.SUCCESSFUL, by, fee);
    }

    /** An attempt that moved no money, kept so the bill can show "Failed". */
    @Transactional(propagation = Propagation.MANDATORY)
    public PaymentTransaction failed(Bill bill, long amount, PaymentMethod method, String reference, ActorRef by) {
        PaymentTransaction tx =
                write(bill, TransactionType.PAYMENT, amount, method, reference, TransactionStatus.FAILED, by, 0);
        audit.recordForPatientAs(by, bill.getHospitalId(), bill.getPatientId(), "Payment failed", "Bill",
                bill.getId(), List.of(new FieldChange(method.label() + " payment", null, amount)));
        return tx;
    }

    private PaymentTransaction write(
            Bill bill, TransactionType type, long amount, PaymentMethod method, String reference,
            TransactionStatus status, ActorRef by, long fee) {
        PaymentTransaction tx = new PaymentTransaction(ids.next(IdSequence.TRANSACTION), bill, type, amount, method,
                reference, status, calendar.now(), by, fee);
        transactions.save(tx);
        bill.apply(tx);
        return tx;
    }

    private void emailReceipt(Bill bill, PaymentTransaction tx) {
        String to = patients.card(bill.getPatientId()).email();
        if (to.isBlank()) return;
        Receipt r = views.receipt(bill, tx);
        String lines = r.lines().stream()
                .filter(l -> l.amount() > 0)
                .map(l -> "  %s × %d  %s".formatted(l.description(), l.qty(), Money.naira(l.amount())))
                .collect(Collectors.joining("\n"));
        mail.send(to, "Receipt for your %s bill at %s".formatted(r.service().label().toLowerCase(Locale.ROOT),
                        r.hospital().name()),
                """
                Hello %s,

                Thank you. %s received %s by %s on %s.

                Bill %s (%s)
                %s
                Balance left: %s

                Receipt %s%s

                %s
                %s
                """.formatted(r.patient().name(), r.hospital().name(), Money.naira(r.amount()), r.method().label(),
                        WHEN.withZone(calendar.zone()).format(r.at()), r.billId(), r.service().label(), lines, Money.naira(r.balanceAfter()),
                        r.transactionId(), r.reference().isBlank() ? "" : " · Ref " + r.reference(),
                        r.hospital().name(), r.hospital().phone()));
    }
}
