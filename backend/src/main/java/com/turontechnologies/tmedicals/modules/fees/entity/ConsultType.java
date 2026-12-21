package com.turontechnologies.tmedicals.modules.fees.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** A kind of consultation and its price. Removing one archives it, so old bills still resolve. */
@Embeddable
public record ConsultType(
        @Column(name = "id", nullable = false) String id,
        @Column(name = "name", nullable = false) String name,
        @Column(name = "fee", nullable = false, precision = 18, scale = 0) BigDecimal fee,
        @Column(name = "description") String description,
        @Column(name = "archived", nullable = false) boolean archived) {}
