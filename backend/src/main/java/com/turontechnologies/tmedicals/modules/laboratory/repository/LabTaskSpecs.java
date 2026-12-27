package com.turontechnologies.tmedicals.modules.laboratory.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for lab request lists. */
public final class LabTaskSpecs {

    private LabTaskSpecs() {}

    public static Specification<LabTask> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<LabTask> patient(String patientId) {
        return (root, query, cb) -> cb.equal(root.get("patientId"), patientId);
    }

    public static Specification<LabTask> status(Collection<LabTaskStatus> statuses) {
        return (root, query, cb) -> root.get("status").in(statuses);
    }

    public static Specification<LabTask> paid(boolean paid) {
        return (root, query, cb) -> cb.equal(root.get("paid"), paid);
    }

    public static Specification<LabTask> completedSince(Instant from) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("completedAt"), from);
    }

    /** Patient name, patient ID or test name. */
    public static Specification<LabTask> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        String compact = like(q.replaceAll("\\s", "").toLowerCase(Locale.ROOT));
        return (root, query, cb) -> {
            var sub = query.subquery(String.class);
            Root<Patient> p = sub.from(Patient.class);
            sub.select(p.get("id")).where(
                    cb.equal(p.get("id"), root.get("patientId")), cb.like(cb.lower(p.get("name")), text, '!'));
            return cb.or(cb.like(cb.lower(root.get("patientId")), compact, '!'),
                    cb.like(root.get("testNames"), text, '!'), cb.exists(sub));
        };
    }
}
