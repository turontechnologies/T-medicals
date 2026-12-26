package com.turontechnologies.tmedicals.modules.laboratory.entity;

import java.util.List;

/** {@code ResultFlag} in domain.ts. */
public final class ResultFlag {

    public static final List<String> ALL = List.of("Normal", "High", "Low", "Abnormal", "Critical");
    public static final String CRITICAL = "Critical";

    private ResultFlag() {}
}
