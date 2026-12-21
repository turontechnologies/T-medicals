package com.turontechnologies.tmedicals.modules.pharmacy.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for prescription lists. */
public final class PharmacyTaskSpecs {

    private PharmacyTaskSpecs() {}

    public static Specification<PharmacyTask> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<PharmacyTask> patient(String patientId) {
        return (root, query, cb) -> cb.equal(root.get("patientId"), patientId);
    }

    public static Specification<PharmacyTask> doctor(String doctorId) {
        return (root, query, cb) -> cb.equal(root.get("doctorId"), doctorId);
    }

    public static Specification<PharmacyTask> status(Collection<PharmacyTaskStatus> statuses) {
        return (root, query, cb) -> root.get("status").in(statuses);
    }

    public static Specification<PharmacyTask> completedSince(Instant from) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("completedAt"), from);
    }

    /** Patient name, patient ID or drug name. */
    public static Specification<PharmacyTask> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        String compact = like(q.replaceAll("\\s", "").toLowerCase(Locale.ROOT));
        return (root, query, cb) -> {
            var sub = query.subquery(String.class);
            Root<Patient> p = sub.from(Patient.class);
            sub.select(p.get("id")).where(
                    cb.equal(p.get("id"), root.get("patientId")), cb.like(cb.lower(p.get("name")), text, '!'));
            return cb.or(cb.like(cb.lower(root.get("patientId")), compact, '!'),
                    cb.like(root.get("drugNames"), text, '!'), cb.exists(sub));
        };
    }
}
