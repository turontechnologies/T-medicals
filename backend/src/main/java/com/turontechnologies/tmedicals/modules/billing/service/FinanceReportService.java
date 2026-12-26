package com.turontechnologies.tmedicals.modules.billing.service;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Amount;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Count;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Kpis;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Outstanding;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Point;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.RefundWaiting;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Series;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.ServiceAmount;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Share;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Summary;
import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.repository.BillRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.BillSpecs;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.billing.repository.TransactionSpecs;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finance reports (contract §10, story HA-07). The rules follow the Finance overview in finance.tsx. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FinanceReportService {

    static final int RECENT = 8;

    private final PaymentTransactionRepository transactions;
    private final BillRepository bills;
    private final BillViews views;
    private final PatientLookup patients;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    public Summary summary(String period, LocalDate from, LocalDate to) {
        currentUser.require(Module.FINANCE, 1, "view finance");
        String hospitalId = currentUser.hospitalId();
        LocalDate[] days = calendar.period(period, from, to);
        var range = calendar.range(days[0], days[1]);

        long collected = 0, payments = 0, online = 0, refunded = 0, refunds = 0;
        Map<BillService, Long> byService = new EnumMap<>(BillService.class);
        for (BillService s : BillService.values()) byService.put(s, 0L);
        for (var t : transactions.totals(hospitalId, TransactionStatus.SUCCESSFUL, range.from(), range.to())) {
            boolean payment = t.getType() == TransactionType.PAYMENT;
            if (payment) {
                collected += t.getAmount();
                payments += t.getTotal();
                if (t.getMethod() == PaymentMethod.ONLINE) online += t.getAmount();
            } else {
                refunded += t.getAmount();
                refunds += t.getTotal();
            }
            byService.merge(t.getService(), payment ? t.getAmount() : -t.getAmount(), Long::sum);
        }
        int percent = collected == 0 ? 0 : (int) Math.round(online * 100.0 / collected);
        var owed = bills.outstanding(hospitalId);
        Kpis kpis = new Kpis(new Count(collected, payments), new Share(online, percent), new Amount(collected - online),
                new Count(refunded, refunds), new Outstanding(owed.getAmount(), owed.getBills()));

        List<ServiceAmount> services = byService.entrySet().stream()
                .map(e -> new ServiceAmount(e.getKey(), Math.max(0, e.getValue())))
                .sorted(Comparator.comparingLong(ServiceAmount::amount).reversed())
                .toList();

        Specification<PaymentTransaction> successful = (root, query, cb) ->
                cb.equal(root.get("status"), TransactionStatus.SUCCESSFUL);
        var recent = views.transactions(transactions.findAll(Specs.all(TransactionSpecs.inHospital(hospitalId),
                        successful, TransactionSpecs.between(range.from(), range.to())),
                PageRequest.of(0, RECENT, Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id")))).getContent());

        return new Summary(days[0], days[1], kpis, services, recent,
                currentUser.get().level(Module.FINANCE.label()) >= 3 ? refundsWaiting(hospitalId) : null);
    }

    private List<RefundWaiting> refundsWaiting(String hospitalId) {
        List<Bill> waiting = bills.findAll(Specs.all(BillSpecs.inHospital(hospitalId), BillSpecs.refundRequested()),
                Sort.by("refundAt", "id"));
        var cards = patients.cards(waiting.stream().map(Bill::getPatientId).toList());
        return waiting.stream()
                .map(b -> new RefundWaiting(b.getId(), b.getRefundAmount(), b.getPatientId(),
                        cards.containsKey(b.getPatientId()) ? cards.get(b.getPatientId()).name() : null))
                .toList();
    }

    /** Collected minus refunded per day (last 30), week (last 12, from Monday) or month (last 12). */
    public Series series(String granularity) {
        currentUser.require(Module.FINANCE, 1, "view finance");
        String hospitalId = currentUser.hospitalId();
        String g = granularity == null ? "monthly" : granularity;
        LocalDate today = calendar.today();
        List<Point> points = new ArrayList<>();
        switch (g) {
            case "daily" -> {
                for (int i = 29; i >= 0; i--) {
                    LocalDate d = today.minusDays(i);
                    points.add(point(hospitalId, dayMonth(d), full(d), d, d));
                }
            }
            case "weekly" -> {
                LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                for (int i = 11; i >= 0; i--) {
                    LocalDate a = monday.minusWeeks(i);
                    points.add(point(hospitalId, dayMonth(a), "Week of " + full(a), a, a.plusDays(6)));
                }
            }
            case "monthly" -> {
                LocalDate first = today.withDayOfMonth(1);
                for (int i = 11; i >= 0; i--) {
                    LocalDate a = first.minusMonths(i);
                    points.add(point(hospitalId, month(a), month(a) + " " + a.getYear(), a,
                            a.with(TemporalAdjusters.lastDayOfMonth())));
                }
            }
            default -> throw new BadRequestException("Choose daily, weekly or monthly.");
        }
        return new Series(g, points);
    }

    private Point point(String hospitalId, String label, String tip, LocalDate from, LocalDate to) {
        var range = calendar.range(from, to);
        long value = 0;
        for (var t : transactions.byType(hospitalId, TransactionStatus.SUCCESSFUL, range.from(), range.to())) {
            value += t.getType() == TransactionType.PAYMENT ? t.getAmount() : -t.getAmount();
        }
        return new Point(label, tip, from, to, value);
    }

    private static String month(LocalDate d) {
        return d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK).substring(0, 3);
    }

    /** "21 Dec" */
    private static String dayMonth(LocalDate d) {
        return d.getDayOfMonth() + " " + month(d);
    }

    /** "21 Dec 2026" */
    private static String full(LocalDate d) {
        return dayMonth(d) + " " + d.getYear();
    }
}
