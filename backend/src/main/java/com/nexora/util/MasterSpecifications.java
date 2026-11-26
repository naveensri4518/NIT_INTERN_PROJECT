package com.nexora.util;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/**
 * Filter builders for master data list endpoints. Each builder returns a no-op specification when its input is
 * absent, so callers can combine them without null checks.
 */
public final class MasterSpecifications {

    private MasterSpecifications() {
    }

    private static <T> Specification<T> none() {
        return (root, query, cb) -> cb.conjunction();
    }

    /** Case-insensitive "contains" across one or more text attributes. */
    @SafeVarargs
    public static <T> Specification<T> textContains(String text, String... attributes) {
        String term = Values.nullIfBlank(text);
        if (term == null) {
            return none();
        }
        String pattern = "%" + term.toLowerCase(java.util.Locale.ROOT) + "%";
        return (root, query, cb) -> {
            List<Predicate> options = new ArrayList<>();
            for (String attribute : attributes) {
                options.add(cb.like(cb.lower(root.get(attribute)), pattern));
            }
            return cb.or(options.toArray(new Predicate[0]));
        };
    }

    public static <T> Specification<T> equalTo(String attribute, Object value) {
        if (value == null) {
            return none();
        }
        return (root, query, cb) -> cb.equal(root.get(attribute), value);
    }

    /** Matches a relation by id, for example product.id. */
    public static <T> Specification<T> relatedIdEquals(String relation, Long id) {
        if (id == null) {
            return none();
        }
        return (root, query, cb) -> cb.equal(root.get(relation).get("id"), id);
    }

    public static <T> Specification<T> activeEquals(Boolean active) {
        if (active == null) {
            return none();
        }
        return (root, query, cb) -> cb.equal(root.get("active"), active);
    }
}
