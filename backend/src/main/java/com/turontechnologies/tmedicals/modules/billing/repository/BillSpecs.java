package com.turontechnologies.tmedicals.modules.billing.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.billing.entity.Bill;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.BillStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.RefundStatus;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for bill lists. Status filters follow {@code BillTotals.of} exactly, rule by rule. */
public final class BillSpecs {

    private BillSpecs() {}

    public static Specification<Bill> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<Bill> forPatient(String patientId) {
        return (root, query, cb) -> cb.equal(root.get("patientId"), patientId);
    }

    public static Specification<Bill> service(BillService service) {
        return service == null ? null : (root, query, cb) -> cb.equal(root.get("service"), service);
    }

    public static Specification<Bill> createdBetween(Instant from, Instant to) {
        return (root, query, cb) -> cb.and(
                from == null ? cb.conjunction() : cb.greaterThanOrEqualTo(root.get("createdAt"), from),
                to == null ? cb.conjunction() : cb.lessThan(root.get("createdAt"), to));
    }

    public static Specification<Bill> refundRequested() {
        return (root, query, cb) -> cb.equal(root.get("refundStatus"), RefundStatus.REQUESTED);
    }

    /** Bill id, patient id or patient name. */
    public static Specification<Bill> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        String compact = like(q.replaceAll("\\s", "").toLowerCase(Locale.ROOT));
        return (root, query, cb) -> {
            var sub = query.subquery(String.class);
            Root<Patient> p = sub.from(Patient.class);
            sub.select(p.get("id")).where(
                    cb.equal(p.get("id"), root.get("patientId")), cb.like(cb.lower(p.get("name")), text, '!'));
            return cb.or(
                    cb.like(cb.lower(root.get("id")), compact, '!'),
                    cb.like(cb.lower(root.get("patientId")), compact, '!'),
                    cb.exists(sub));
        };
    }

    public static Specification<Bill> status(BillStatus status) {
        if (status == null) return null;
        return (root, query, cb) -> {
            Rules r = new Rules(root, cb);
            return switch (status) {
                case CANCELLED -> r.cancelled;
                case REFUNDED -> cb.and(cb.not(r.cancelled), r.refunded);
                case FULLY_PAID -> cb.and(cb.not(r.cancelled), cb.not(r.refunded), r.fullyPaid);
                case PARTIALLY_PAID -> cb.and(cb.not(r.cancelled), cb.not(r.refunded), cb.not(r.fullyPaid),
                        cb.gt(r.net, 0L));
                case FAILED -> cb.and(cb.not(r.cancelled), cb.not(r.refunded), cb.not(r.fullyPaid),
                        cb.le(r.net, 0L), cb.isTrue(root.get("failedAttempt")));
                case UNPAID -> cb.and(cb.not(r.cancelled), cb.not(r.refunded), cb.not(r.fullyPaid),
                        cb.le(r.net, 0L), cb.isFalse(root.get("failedAttempt")));
            };
        };
    }

    /** The conditions of {@code BillTotals.of}, as SQL. */
    private static final class Rules {
        final Expression<Long> net;
        final Predicate cancelled;
        final Predicate refunded;
        final Predicate fullyPaid;

        Rules(Root<Bill> root, CriteriaBuilder cb) {
            Expression<Long> total = root.get("total");
            Expression<Long> paid = root.get("paid");
            Expression<Long> refundedAmount = root.get("refunded");
            net = cb.diff(paid, refundedAmount);
            cancelled = cb.isNotNull(root.get("cancelledAt"));
            refunded = cb.and(cb.gt(refundedAmount, 0L), cb.ge(refundedAmount, paid), cb.gt(paid, 0L));
            fullyPaid = cb.or(
                    cb.and(cb.gt(total, 0L), cb.ge(net, total)),
                    cb.and(cb.equal(total, 0L), cb.equal(net, 0L)));
        }
    }
}
