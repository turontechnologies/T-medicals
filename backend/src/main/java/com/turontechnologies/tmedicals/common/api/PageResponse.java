package com.turontechnologies.tmedicals.common.api;

import java.util.List;
import org.springframework.data.domain.Page;

/** Stable pagination shape (Spring's {@code Page} JSON is not a public contract). */
public record PageResponse<T>(
        List<T> content, int page, int size, long totalElements, int totalPages, boolean last) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast());
    }
}
