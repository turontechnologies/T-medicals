package com.turontechnologies.tmedicals.modules.pharmacy.repository;

import static com.turontechnologies.tmedicals.common.persistence.Specs.like;

import com.turontechnologies.tmedicals.modules.pharmacy.entity.Drug;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.StockStatus;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Filters for the drug list. The stock rules mirror {@link StockStatus#of}. */
public final class DrugSpecs {

    private DrugSpecs() {}

    public static Specification<Drug> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<Drug> named(String q) {
        if (q == null || q.isBlank()) return null;
        String text = like(q.trim().toLowerCase(Locale.ROOT));
        return (root, query, cb) -> cb.like(cb.lower(root.get("name")), text, '!');
    }

    public static Specification<Drug> category(String category) {
        if (category == null || category.isBlank()) return null;
        return (root, query, cb) -> cb.equal(root.get("category"), category.trim());
    }

    /** Can be prescribed: some left and not expired. */
    public static Specification<Drug> available(LocalDate today) {
        return (root, query, cb) -> cb.and(
                cb.greaterThan(root.get("qty"), 0), cb.greaterThanOrEqualTo(root.<LocalDate>get("expiry"), today));
    }

    public static Specification<Drug> stock(StockStatus status, LocalDate today) {
        if (status == null) return null;
        LocalDate soon = today.plusDays(StockStatus.EXPIRING_DAYS);
        return (root, query, cb) -> {
            var expiry = root.<LocalDate>get("expiry");
            var qty = root.<Integer>get("qty");
            var reorder = root.<Integer>get("reorder");
            var notExpired = cb.greaterThanOrEqualTo(expiry, today);
            return switch (status) {
                case EXPIRED -> cb.lessThan(expiry, today);
                case OUT_OF_STOCK -> cb.and(notExpired, cb.lessThanOrEqualTo(qty, 0));
                case LOW_STOCK -> cb.and(notExpired, cb.greaterThan(qty, 0), cb.lessThanOrEqualTo(qty, reorder));
                case EXPIRING_SOON -> cb.and(notExpired, cb.greaterThan(qty, reorder), cb.lessThanOrEqualTo(expiry, soon));
                case IN_STOCK -> cb.and(cb.greaterThan(qty, reorder), cb.greaterThan(expiry, soon), cb.greaterThan(qty, 0));
            };
        };
    }
}
