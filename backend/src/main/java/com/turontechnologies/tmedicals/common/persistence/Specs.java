package com.turontechnologies.tmedicals.common.persistence;

import java.util.Arrays;
import java.util.Objects;
import org.springframework.data.jpa.domain.Specification;

/** Combines list filters. A filter the caller didn't send is null and is left out. */
public final class Specs {

    private Specs() {}

    @SafeVarargs
    public static <T> Specification<T> all(Specification<T>... specs) {
        return Specification.allOf(Arrays.stream(specs).filter(Objects::nonNull).toList());
    }

    /** A contains-pattern for {@code like(..., '!')}, with LIKE wildcards in the input treated as text. */
    public static String like(String value) {
        return "%" + value.replace("!", "!!").replace("%", "!%").replace("_", "!_").replace("[", "![") + "%";
    }
}
