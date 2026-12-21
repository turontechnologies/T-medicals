package com.turontechnologies.tmedicals.modules.billing.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentTransaction;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for transaction lists. */
public final class TransactionSpecs {

    private TransactionSpecs() {}

    public static Specification<PaymentTransaction> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<PaymentTransaction> bill(String billId) {
        return billId == null || billId.isBlank()
                ? null
                : (root, query, cb) -> cb.like(cb.lower(root.get("billId")),
                        like(billId.trim().toLowerCase(Locale.ROOT)), '!');
    }

    public static Specification<PaymentTransaction> method(PaymentMethod method) {
        return method == null ? null : (root, query, cb) -> cb.equal(root.get("method"), method);
    }

    public static Specification<PaymentTransaction> service(BillService service) {
        return service == null ? null : (root, query, cb) -> cb.equal(root.get("service"), service);
    }

    public static Specification<PaymentTransaction> type(TransactionType type) {
        return type == null ? null : (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    public static Specification<PaymentTransaction> between(Instant from, Instant to) {
        return (root, query, cb) -> cb.and(
                from == null ? cb.conjunction() : cb.greaterThanOrEqualTo(root.get("at"), from),
                to == null ? cb.conjunction() : cb.lessThan(root.get("at"), to));
    }

    /** Transaction id, bill id, payment reference or patient name. */
    public static Specification<PaymentTransaction> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        return (root, query, cb) -> {
            var sub = query.subquery(String.class);
            Root<Patient> p = sub.from(Patient.class);
            sub.select(p.get("id")).where(
                    cb.equal(p.get("id"), root.get("patientId")), cb.like(cb.lower(p.get("name")), text, '!'));
            return cb.or(
                    cb.like(cb.lower(root.get("id")), text, '!'),
                    cb.like(cb.lower(root.get("billId")), text, '!'),
                    cb.like(cb.lower(root.get("reference")), text, '!'),
                    cb.exists(sub));
        };
    }
}
