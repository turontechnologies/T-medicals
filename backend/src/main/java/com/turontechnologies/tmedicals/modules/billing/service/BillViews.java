package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.entity.Actor;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.billing.dto.PatientBrief;
import com.turontechnologies.tmedicals.modules.billing.dto.Receipt;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillTotals;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup.Card;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Turns bills and transactions into API shapes, loading the patients they name in one query. */
@Component
@RequiredArgsConstructor
public class BillViews {

    private final PaymentTransactionRepository transactions;
    private final PatientLookup patients;
    private final HospitalLookup hospitals;

    /** Who may open a bill at all: finance, reception, pharmacy or the lab. */
    public static boolean canOpen(AuthenticatedUser u) {
        return level(u, Module.FINANCE) >= 1 || level(u, Module.PATIENTS) >= 2 || level(u, Module.PHARMACY) >= 1
                || level(u, Module.LABORATORY) >= 1;
    }

    public static int level(AuthenticatedUser u, Module m) {
        return u.level(m.label());
    }

    public BillResponse full(Bill b, AuthenticatedUser me) {
        Card p = patients.card(b.getPatientId());
        List<TransactionResponse> txs = transactions.findByBillIdOrderByAtDescIdDesc(b.getId()).stream()
                .map(t -> TransactionResponse.from(t, p.name()))
                .toList();
        return full(b, p, txs, me);
    }

    BillResponse full(Bill b, Card p, List<TransactionResponse> txs, AuthenticatedUser me) {
        BillTotals t = b.totals();
        int finance = me == null ? 0 : level(me, Module.FINANCE);
        boolean open = !b.isCancelled();
        // No caller: a read-only view for a Super Admin, with no actions.
        var can = me == null ? new BillResponse.Can(false, false, false, false, false) : new BillResponse.Can(
                open && t.balance() > 0,
                open && t.balance() > 0 && finance >= 2,
                finance >= 2 && t.net() > 0 && !b.refundPending(),
                finance >= 3 && b.refundPending() && !b.getRefundRequestedBy().id().equals(me.id()),
                finance >= 3 && open && t.net() == 0 && b.getService() != BillService.REGISTRATION);
        return new BillResponse(
                b.getId(), b.getHospitalId(), brief(p), b.getPatientId(), b.getService(),
                new BillResponse.Ref(b.getRefType(), b.getRefId()), List.copyOf(b.getLines()), b.getCreatedAt(),
                b.getCreatedBy().ref(),
                b.getAdjustments().stream()
                        .map(a -> new BillResponse.Adjustment(a.at(),
                                new ActorRef(a.byId(), a.byName(), a.byRole()),
                                a.line(), a.fromAmount(), a.toAmount(), a.reason()))
                        .toList(),
                b.isCancelled()
                        ? new BillResponse.Cancellation(b.getCancelledBy().ref(), b.getCancelledAt(), b.getCancelReason())
                        : null,
                b.getRefundStatus() == null
                        ? null
                        : new BillResponse.Refund(b.getRefundAmount(), b.getRefundReason(), b.getRefundStatus(),
                                b.getRefundRequestedBy().ref(), b.getRefundAt(), ref(b.getRefundDecidedBy()),
                                b.getRefundDecidedAt(), b.getRefundNote()),
                t, b.partialAllowed(), txs, can);
    }

    public List<BillRow> rows(List<Bill> bills) {
        Map<String, Card> byId = patients.cards(bills.stream().map(Bill::getPatientId).collect(Collectors.toSet()));
        return bills.stream()
                .map(b -> new BillRow(b.getId(), b.getService(), b.getCreatedAt(), b.getPatientId(),
                        brief(byId.get(b.getPatientId())), b.totals(), b.getRefundStatus()))
                .toList();
    }

    public List<TransactionResponse> transactions(List<PaymentTransaction> txs) {
        Map<String, Card> byId =
                patients.cards(txs.stream().map(PaymentTransaction::getPatientId).collect(Collectors.toSet()));
        return txs.stream()
                .map(t -> TransactionResponse.from(t, name(byId.get(t.getPatientId()))))
                .toList();
    }

    public Receipt receipt(Bill b, PaymentTransaction tx) {
        Card p = patients.card(b.getPatientId());
        var h = hospitals.contact(b.getHospitalId());
        return new Receipt(
                new Receipt.Hospital(h.name(), h.address(), h.phone(), h.logo()), tx.getId(), b.getId(), tx.getAt(),
                new Receipt.Person(p.id(), p.name()), b.getService(), List.copyOf(b.getLines()), tx.getAmount(),
                tx.getMethod(), tx.getReference(), b.totals().balance(),
                new Receipt.Person(tx.getRecordedBy().id(), tx.getRecordedBy().name()));
    }

    private static PatientBrief brief(Card p) {
        return p == null ? null : new PatientBrief(p.id(), p.name(), p.photo());
    }

    private static String name(Card p) {
        return p == null ? null : p.name();
    }

    private static ActorRef ref(Actor a) {
        return a == null ? null : a.ref();
    }
}
