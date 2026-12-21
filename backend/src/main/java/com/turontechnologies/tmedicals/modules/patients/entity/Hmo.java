package com.turontechnologies.tmedicals.modules.patients.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Health insurance. A self-pay patient has none. */
@Embeddable
public record Hmo(@Column(name = "hmo_provider") String provider, @Column(name = "hmo_number") String number) {}
