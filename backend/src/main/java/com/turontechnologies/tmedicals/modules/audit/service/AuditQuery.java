package com.turontechnologies.tmedicals.modules.audit.service;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Searches the audit log with criteria queries. Kept apart from the repository on purpose: a
 * specification executor would bring a delete method with it, and audit rows are never deleted.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class AuditQuery {

    private final EntityManager em;

    /**
     * Every field is optional. {@code platformOnly} means entries with no hospital; {@code byIds} and
     * {@code actionContains} narrow further.
     */
    record Filter(
            String hospitalId, boolean platformOnly, String q, String entity, String entityId, String patientId,
            String byId, Collection<String> byIds, String actionContains, Instant from, Instant to) {}

    Page<AuditEntry> search(Filter f, Pageable page) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        var query = cb.createQuery(AuditEntry.class);
        Root<AuditEntry> root = query.from(AuditEntry.class);
        query.where(where(cb, root, f)).orderBy(cb.desc(root.get("at")), cb.desc(root.get("id")));
        List<AuditEntry> rows = em.createQuery(query)
                .setFirstResult((int) page.getOffset())
                .setMaxResults(page.getPageSize())
                .getResultList();

        var count = cb.createQuery(Long.class);
        Root<AuditEntry> counted = count.from(AuditEntry.class);
        count.select(cb.count(counted)).where(where(cb, counted, f));
        return new PageImpl<>(rows, page, em.createQuery(count).getSingleResult());
    }

    private static Predicate[] where(CriteriaBuilder cb, Root<AuditEntry> r, Filter f) {
        List<Predicate> p = new ArrayList<>();
        if (f.hospitalId() != null) p.add(cb.equal(r.get("hospitalId"), f.hospitalId()));
        if (f.platformOnly()) p.add(cb.isNull(r.get("hospitalId")));
        if (f.entity() != null) p.add(cb.equal(r.get("entity"), f.entity()));
        if (f.entityId() != null) p.add(cb.equal(r.get("entityId"), f.entityId()));
        if (f.patientId() != null) p.add(cb.equal(r.get("patientId"), f.patientId()));
        if (f.byId() != null) p.add(cb.equal(r.get("byId"), f.byId()));
        if (f.byIds() != null) {
            p.add(f.byIds().isEmpty() ? cb.disjunction() : r.get("byId").in(f.byIds()));
        }
        if (f.actionContains() != null) {
            p.add(cb.like(cb.lower(r.get("action")), Specs.like(f.actionContains().toLowerCase(Locale.ROOT)), '!'));
        }
        if (f.from() != null) p.add(cb.greaterThanOrEqualTo(r.get("at"), f.from()));
        if (f.to() != null) p.add(cb.lessThan(r.get("at"), f.to()));
        if (f.q() != null) {
            String like = Specs.like(f.q().toLowerCase(Locale.ROOT));
            p.add(cb.or(
                    cb.like(cb.lower(r.get("action")), like, '!'),
                    cb.like(cb.lower(r.get("byName")), like, '!'),
                    cb.like(cb.lower(r.get("byId")), like, '!'),
                    cb.like(cb.lower(r.get("entityId")), like, '!'),
                    cb.like(cb.lower(r.get("patientId")), like, '!')));
        }
        return p.toArray(Predicate[]::new);
    }
}
