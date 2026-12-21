package com.turontechnologies.tmedicals.modules.fees.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** A laboratory test and its price. Removing one archives it, so old bills still resolve. */
@Embeddable
public record LabTestDef(
        @Column(name = "id", nullable = false) String id,
        @Column(name = "name", nullable = false) String name,
        @Column(name = "price", nullable = false, precision = 18, scale = 0) BigDecimal price,
        @Column(name = "unit", nullable = false) String unit,
        @Column(name = "range_text", nullable = false) String range,
        @Column(name = "archived", nullable = false) boolean archived) {}
