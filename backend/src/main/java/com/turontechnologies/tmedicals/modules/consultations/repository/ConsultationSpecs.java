package com.turontechnologies.tmedicals.modules.consultations.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for consultation lists. */
public final class ConsultationSpecs {

    /** The {@code doctorId} filter value for "no doctor yet". */
    public static final String UNASSIGNED = "none";

    private ConsultationSpecs() {}

    public static Specification<Consultation> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<Consultation> patient(String patientId) {
        return (root, query, cb) -> cb.equal(root.get("patientId"), patientId);
    }

    public static Specification<Consultation> status(Collection<ConsultationStatus> statuses) {
        return (root, query, cb) -> root.get("status").in(statuses);
    }

    public static Specification<Consultation> doctor(String doctorId) {
        if (doctorId == null || doctorId.isBlank()) return null;
        if (doctorId.equals(UNASSIGNED)) return (root, query, cb) -> cb.isNull(root.get("doctorId"));
        return (root, query, cb) -> cb.equal(root.get("doctorId"), doctorId);
    }

    public static Specification<Consultation> between(String field, Instant from, Instant to) {
        if (from == null && to == null) return null;
        return (root, query, cb) -> cb.and(
                from == null ? cb.conjunction() : cb.greaterThanOrEqualTo(root.get(field), from),
                to == null ? cb.conjunction() : cb.lessThan(root.get(field), to));
    }

    /** A doctor's own consultations, plus unassigned ones that aren't finished. */
    public static Specification<Consultation> visibleToDoctor(String staffId) {
        return (root, query, cb) -> cb.or(
                cb.equal(root.get("doctorId"), staffId),
                cb.and(cb.isNull(root.get("doctorId")),
                        cb.notEqual(root.get("status"), ConsultationStatus.COMPLETED)));
    }

    /** Patient name or patient ID. */
    public static Specification<Consultation> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        String compact = like(q.replaceAll("\\s", "").toLowerCase(Locale.ROOT));
        return (root, query, cb) -> {
            var sub = query.subquery(String.class);
            Root<Patient> p = sub.from(Patient.class);
            sub.select(p.get("id")).where(
                    cb.equal(p.get("id"), root.get("patientId")), cb.like(cb.lower(p.get("name")), text, '!'));
            return cb.or(cb.like(cb.lower(root.get("patientId")), compact, '!'), cb.exists(sub));
        };
    }
}
