package com.turontechnologies.tmedicals.modules.staff.dto;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import java.util.List;

/** The Work tab (contract §11.6). {@code value} is a number, or text for money ("₦12,000"). */
public record StaffWork(String kind, String title, List<Stat> stats, PageResponse<?> rows) {

    public record Stat(String label, Object value) {}
}
