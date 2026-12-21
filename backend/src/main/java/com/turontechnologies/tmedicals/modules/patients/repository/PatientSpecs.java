package com.turontechnologies.tmedicals.modules.patients.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for the patient list. Every list starts from {@link #inHospital}. */
public final class PatientSpecs {

    private PatientSpecs() {}

    public static Specification<Patient> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<Patient> status(PatientStatus status) {
        return status == null ? null : (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Patient> sex(String sex) {
        return sex == null || sex.isBlank() ? null : (root, query, cb) -> cb.equal(root.get("sex"), sex);
    }

    /** Name, patient id or phone. Spaces don't matter in ids and phone numbers. */
    public static Specification<Patient> matching(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        String compact = like(q.replaceAll("\\s", "").toLowerCase(Locale.ROOT));
        String digits = Patient.digits(q);
        return (root, query, cb) -> {
            var byName = cb.like(cb.lower(root.get("name")), text, '!');
            var byId = cb.like(cb.lower(root.get("id")), compact, '!');
            return digits.length() >= 3
                    ? cb.or(byName, byId, cb.like(root.get("phoneDigits"), like(digits), '!'))
                    : cb.or(byName, byId);
        };
    }
}
