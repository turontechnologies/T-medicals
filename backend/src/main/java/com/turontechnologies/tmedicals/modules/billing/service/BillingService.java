package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.modules.notifications.service.Notifier;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentInput;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentResult;
import com.turontechnologies.tmedicals.modules.billing.dto.Receipt;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundDecisionInput;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundDecisionResult;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundInput;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.BillLine;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.RefType;
import com.turontechnologies.tmedicals.modules.billing.event.BillCancelled;
import com.turontechnologies.tmedicals.modules.billing.event.BillFullyPaid;
import com.turontechnologies.tmedicals.modules.billing.repository.BillRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.BillSpecs;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bills, offline payments, refunds and cancellation for the signed-in hospital (contract §9).
 * Every change to a bill's money locks the bill row first.
 */
@Service
@RequiredArgsConstructor
public class BillingService {

    private static final String ENTITY = "Bill";

    private final BillRepository bills;
    private final PaymentTransactionRepository transactions;
    private final IdGenerator ids;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final PaymentRecorder recorder;
    private final BillViews views;
    private final ApplicationEventPublisher events;
    private final Notifier notifier;
    private final BillMailer mailer;

    /* ---------- For other modules ---------- */

    /** Emails the patient a bill just created (contract §6.7 step 4). Nothing for patients without email. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void emailNewBill(String billId) {
        bills.findById(billId).ifPresent(mailer::newBill);
    }

    /**
     * Raises a bill. Joins the caller's transaction, so the bill and the record it pays for are
     * saved together. A bill for ₦0 counts as paid straight away.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Bill create(
            String hospitalId, String patientId, BillService service, RefType refType, String refId,
            List<BillLine> lines) {
        ActorRef by = currentUser.actor();
        Bill bill = bills.save(new Bill(ids.next(IdSequence.BILL), hospitalId, patientId, service, refType, refId, by,
                lines));
        audit.recordForPatient(hospitalId, patientId, "Bill created", ENTITY, bill.getId(),
                List.of(new FieldChange("Amount", null, bill.getTotal())));
        if (bill.getTotal() == 0) {
            events.publishEvent(new BillFullyPaid(bill.getId(), hospitalId, patientId, service, refType, refId,
                    calendar.now()));
        }
        return bill;
    }

    /**
     * Bills fewer of one line (the patient already has some of a drug). Refused when the bill
     * would drop below what has been paid: that needs a refund instead.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BillTotals adjustLine(String billId, int index, int qty, String reason) {
        Bill bill = lock(billId);
        BillLine line = bill.getLines().get(index);
        long newTotal = bill.getTotal() - line.amount() + (long) qty * line.unit();
        if (newTotal < bill.totals().net()) {
            throw new ConflictException("This would put the bill below what’s been paid. Request a refund instead.");
        }
        BillStatus before = bill.totals().status();
        bill.adjustLine(index, qty, reason, currentUser.actor(), calendar.now());
        adjusted(bill, line.description(), line.amount(), bill.getLines().get(index).amount(), before);
        return bill.totals();
    }

    /** Swaps one line for another (an approved drug substitution). Only while nothing is paid. */
    @Transactional(propagation = Propagation.MANDATORY)
    public BillTotals replaceLine(String billId, int index, BillLine after, String reason) {
        Bill bill = lock(billId);
        if (bill.totals().net() > 0) {
            throw new ConflictException(
                    "This bill already has payments, so the drug can’t be swapped here. Cancel and re-prescribe.");
        }
        BillStatus before = bill.totals().status();
        long from = bill.getLines().get(index).amount();
        bill.replaceLine(index, after, reason, currentUser.actor(), calendar.now());
        adjusted(bill, after.description(), from, after.amount(), before);
        return bill.totals();
    }

    /**
     * The service a bill pays for was called off. An unpaid bill is cancelled; a paid one gets a
     * refund request for everything paid, for finance to approve. Returns the refund asked for, or 0.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long serviceCancelled(String billId, String reason) {
        Bill bill = lock(billId);
        if (bill.isCancelled()) return 0;
        long net = bill.totals().net();
        if (net > 0) {
            if (bill.refundPending()) {
                throw new ConflictException("This bill already has a refund waiting for approval.");
            }
            bill.requestRefund(net, reason, currentUser.actor(), calendar.now());
            audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Refund requested", ENTITY,
                    bill.getId(), List.of(new FieldChange("Refund", null, net), new FieldChange("Reason", null, reason)));
            refundRequested(bill, net);
            return net;
        }
        bill.cancel(currentUser.actor(), calendar.now(), reason);
        events.publishEvent(new BillCancelled(bill.getId(), bill.getHospitalId(), bill.getPatientId(),
                bill.getService(), bill.getRefType(), bill.getRefId(), reason, bill.getCancelledAt()));
        audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Bill cancelled", ENTITY, bill.getId(),
                List.of(new FieldChange("Reason", null, reason)));
        return 0;
    }

    /**
     * Strikes out the line for a test that can't be done (amount 0, noted as an adjustment). If
     * that leaves more paid than the bill now costs, the excess is returned: with {@code refund},
     * a refund request for it goes to finance; otherwise the caller keeps it as patient credit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long strikeTestLine(String billId, String testId, String reason, boolean refund) {
        Bill bill = lock(billId);
        int index = -1;
        for (int i = 0; i < bill.getLines().size(); i++) {
            BillLine l = bill.getLines().get(i);
            if (testId.equals(l.testId()) && l.amount() > 0) {
                index = i;
                break;
            }
        }
        if (index < 0) return 0;
        BillLine line = bill.getLines().get(index);
        long netBefore = bill.totals().net();
        long over = Math.max(0, netBefore - Math.max(bill.getTotal() - line.amount(), 0))
                - Math.max(0, netBefore - bill.getTotal());
        if (over > 0 && refund && bill.refundPending()) {
            throw new ConflictException("This bill already has a refund waiting for approval.");
        }
        BillStatus before = bill.totals().status();
        bill.adjustLine(index, 0, reason, currentUser.actor(), calendar.now());
        adjusted(bill, line.description(), line.amount(), 0, before);
        if (over > 0 && refund) {
            bill.requestRefund(over, reason, currentUser.actor(), calendar.now());
            audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Refund requested", ENTITY,
                    bill.getId(), List.of(new FieldChange("Refund", null, over), new FieldChange("Reason", null, reason)));
            refundRequested(bill, over);
        }
        return over;
    }

    /** Finance managers approve refunds, so they hear about each request, by email too (contract §14). */
    private void refundRequested(Bill bill, long amount) {
        notifier.toTeam(bill.getHospitalId(), Module.FINANCE, 3, NotificationType.BILL,
                "Refund of %s on %s needs approval".formatted(naira(amount), bill.getId()),
                NotificationLink.bill(bill.getId()), true);
    }

    private void adjusted(Bill bill, String line, long from, long to, BillStatus before) {
        audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Bill adjusted", ENTITY, bill.getId(),
                List.of(new FieldChange(line, from, to)));
        if (before != BillStatus.FULLY_PAID && bill.totals().status() == BillStatus.FULLY_PAID) {
            events.publishEvent(new BillFullyPaid(bill.getId(), bill.getHospitalId(), bill.getPatientId(),
                    bill.getService(), bill.getRefType(), bill.getRefId(), calendar.now()));
        }
    }

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public BillResponse get(String id) {
        AuthenticatedUser me = requireOpen();
        return views.full(find(id), me);
    }

    @Transactional(readOnly = true)
    public PageResponse<BillRow> list(BillFilter filter, Pageable pageable) {
        currentUser.require(Module.FINANCE, 1, "view bills");
        Page<Bill> page = bills.findAll(filter.spec(currentUser.hospitalId(), calendar), pageable);
        return PageResponse.from(new PageImpl<>(views.rows(page.getContent()), pageable, page.getTotalElements()));
    }

    /** The totals of each of these bills, for list rows. Bills of other hospitals are left out. */
    @Transactional(readOnly = true)
    public Map<String, BillTotals> totals(String hospitalId, Collection<String> billIds) {
        if (billIds.isEmpty()) return Map.of();
        return bills.findAllById(Set.copyOf(billIds)).stream()
                .filter(b -> b.getHospitalId().equals(hospitalId))
                .collect(Collectors.toMap(Bill::getId, Bill::totals));
    }

    /** The full bill as the caller sees it. For modules that raise a bill and return it. */
    @Transactional(readOnly = true)
    public BillResponse view(Bill bill) {
        return views.full(bill, currentUser.get());
    }

    /** What is still owed on each of these bills, for list rows. Bills of other hospitals are left out. */
    @Transactional(readOnly = true)
    public Map<String, Long> balances(String hospitalId, Collection<String> billIds) {
        if (billIds.isEmpty()) return Map.of();
        return bills.findAllById(Set.copyOf(billIds)).stream()
                .filter(b -> b.getHospitalId().equals(hospitalId))
                .collect(Collectors.toMap(Bill::getId, b -> b.totals().balance()));
    }

    /* ---------- Read-only, for Super Admins (contract §16.4). The caller checks access. ---------- */

    /** Every bill of one patient, newest first. */
    @Transactional(readOnly = true)
    public List<BillRow> readOnlyRows(String hospitalId, String patientId) {
        return views.rows(bills.findAll(
                Specs.all(BillSpecs.inHospital(hospitalId), BillSpecs.forPatient(patientId)),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
    }

    /** One of the patient's bills in full with no actions, or empty when it isn't theirs. */
    @Transactional(readOnly = true)
    public java.util.Optional<BillResponse> readOnly(String patientId, String id) {
        return bills.findById(id).filter(b -> b.getPatientId().equals(patientId)).map(b -> views.full(b, null));
    }

    /** A patient's bills, for the profile. The patient module has already checked the patient. */
    @Transactional(readOnly = true)
    public PageResponse<BillRow> forPatient(String patientId, Pageable pageable) {
        String hospitalId = currentUser.hospitalId();
        Page<Bill> page = bills.findAll(
                Specs.all(BillSpecs.inHospital(hospitalId), BillSpecs.forPatient(patientId)), pageable);
        return PageResponse.from(new PageImpl<>(views.rows(page.getContent()), pageable, page.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public List<BillRow> export(BillFilter filter, Pageable firstRows) {
        currentUser.require(Module.FINANCE, 1, "export bills");
        return views.rows(bills.findAll(filter.spec(currentUser.hospitalId(), calendar), firstRows).getContent());
    }

    @Transactional(readOnly = true)
    public Receipt receipt(String transactionId) {
        requireOpen();
        PaymentTransaction tx = transactions.findByIdAndHospitalId(transactionId, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Transaction", transactionId));
        return views.receipt(find(tx.getBillId()), tx);
    }

    /* ---------- Payments ---------- */

    /** Cash, bank transfer or POS, taken at the counter. Online payments go through Paystack. */
    @Transactional
    public PaymentResult payOffline(String id, PaymentInput input) {
        currentUser.require(Module.FINANCE, 2, "record payments");
        if (input.method() == PaymentMethod.ONLINE) {
            throw new BadRequestException("Online payments are only recorded after the provider confirms them.");
        }
        String reference = input.reference() == null ? "" : input.reference().trim();
        if (reference.isEmpty()
                && (input.method() == PaymentMethod.BANK_TRANSFER || input.method() == PaymentMethod.POS)) {
            throw FieldErrorsException.of("reference", "Add the reference so Finance can match this payment.");
        }
        Bill bill = lock(id);
        checkPayable(bill, input.amount());
        PaymentTransaction tx = recorder.payment(bill, input.amount(), input.method(), reference, currentUser.actor());
        return result(bill, tx);
    }

    /** The rules every payment meets, offline or before an online checkout opens. */
    public static void checkPayable(Bill bill, Long amount) {
        BillTotals t = bill.totals();
        if (bill.isCancelled()) throw new ConflictException("This bill was cancelled.");
        if (t.balance() <= 0) throw new ConflictException("This bill is already paid.");
        if (amount == null || amount <= 0) throw FieldErrorsException.of("amount", "Enter the amount received.");
        if (amount > t.balance()) {
            throw new ConflictException("That’s more than the %s still owed.".formatted(naira(t.balance())));
        }
        if (!bill.partialAllowed() && amount < t.balance()) {
            throw new ConflictException("%s bills must be paid in full.".formatted(bill.getService().label()));
        }
    }

    /* ---------- Refunds ---------- */

    @Transactional
    public BillResponse requestRefund(String id, RefundInput input) {
        currentUser.require(Module.FINANCE, 2, "request refunds");
        Bill bill = lock(id);
        BillTotals t = bill.totals();
        if (bill.refundPending()) throw new ConflictException("This bill already has a refund waiting for approval.");
        if (t.net() <= 0) throw new ConflictException("Nothing has been paid on this bill.");
        if (input.amount() > t.net()) {
            throw new ConflictException("You can refund at most %s.".formatted(naira(t.net())));
        }
        bill.requestRefund(input.amount(), input.reason().trim(), currentUser.actor(), calendar.now());
        audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Refund requested", ENTITY, bill.getId(),
                List.of(new FieldChange("Refund", null, input.amount()),
                        new FieldChange("Reason", null, input.reason().trim())));
        refundRequested(bill, input.amount());
        return views.full(bill, currentUser.get());
    }

    @Transactional
    public RefundDecisionResult decideRefund(String id, RefundDecisionInput input) {
        currentUser.require(Module.FINANCE, 3, "approve refunds");
        Bill bill = lock(id);
        if (!bill.refundPending()) throw new ConflictException("There’s no refund waiting on this bill.");
        ActorRef me = currentUser.actor();
        if (bill.getRefundRequestedBy().id().equals(me.id())) {
            throw new ForbiddenException("You can’t approve your own refund request.");
        }
        String note = input.note() == null ? "" : input.note().trim();
        PaymentTransaction tx = null;
        if (input.approve()) {
            long amount = bill.getRefundAmount();
            if (amount > bill.totals().net()) {
                throw new ConflictException(
                        "Only %s is left paid on this bill now. Reject this refund and ask for a new one."
                                .formatted(naira(bill.totals().net())));
            }
            tx = recorder.refund(bill, amount, me);
        } else if (note.isEmpty()) {
            throw FieldErrorsException.of("note", "Give a reason for rejecting.");
        }
        bill.decideRefund(input.approve(), note.isEmpty() ? null : note, me, calendar.now());
        audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(),
                input.approve() ? "Refund approved" : "Refund rejected", ENTITY, bill.getId(),
                note.isEmpty() ? List.of() : List.of(new FieldChange("Note", null, note)));
        notifier.toStaff(bill.getHospitalId(), List.of(bill.getRefundRequestedBy().id()), NotificationType.BILL,
                "Refund of %s on %s %s".formatted(naira(bill.getRefundAmount()), bill.getId(),
                        input.approve() ? "approved" : "rejected"),
                NotificationLink.bill(bill.getId()), false);
        BillResponse view = views.full(bill, currentUser.get());
        return new RefundDecisionResult(view, tx == null ? null : views.transactions(List.of(tx)).getFirst());
    }

    /* ---------- Cancelling ---------- */

    @Transactional
    public BillResponse cancel(String id, String reason) {
        currentUser.require(Module.FINANCE, 3, "cancel bills");
        Bill bill = lock(id);
        if (bill.isCancelled()) throw new ConflictException("This bill is already cancelled.");
        if (bill.getService() == BillService.REGISTRATION) {
            throw new ConflictException("Registration bills can’t be cancelled. Suspend the patient instead.");
        }
        if (bill.totals().net() > 0) {
            throw new ConflictException("This bill has payments. Refund them instead of cancelling.");
        }
        bill.cancel(currentUser.actor(), calendar.now(), reason.trim());
        events.publishEvent(new BillCancelled(bill.getId(), bill.getHospitalId(), bill.getPatientId(),
                bill.getService(), bill.getRefType(), bill.getRefId(), reason.trim(), bill.getCancelledAt()));
        audit.recordForPatient(bill.getHospitalId(), bill.getPatientId(), "Bill cancelled", ENTITY, bill.getId(),
                List.of(new FieldChange("Reason", null, reason.trim())));
        return views.full(bill, currentUser.get());
    }

    /* ---------- Helpers ---------- */

    PaymentResult result(Bill bill, PaymentTransaction tx) {
        BillResponse view = views.full(bill, currentUser.get());
        TransactionResponse t = TransactionResponse.from(tx, view.patient().name());
        return new PaymentResult(view, t, views.receipt(bill, tx));
    }

    private AuthenticatedUser requireOpen() {
        AuthenticatedUser me = currentUser.get();
        currentUser.hospitalId();
        if (!BillViews.canOpen(me)) {
            throw new ForbiddenException("Your role can’t view bills. Ask your hospital admin for access.");
        }
        return me;
    }

    private Bill find(String id) {
        return bills.findByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private Bill lock(String id) {
        return bills.lockByIdAndHospitalId(id, currentUser.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }
}
