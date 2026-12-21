package com.turontechnologies.tmedicals.modules.hospital.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Someone named at onboarding to run the hospital. Activation turns each one into a Global Admin. */
@Embeddable
public record AdminContact(
        @Column(name = "name", nullable = false) String name,
        @Column(name = "email", nullable = false) String email,
        @Column(name = "phone", nullable = false) String phone,
        @Column(name = "title", nullable = false) String title) {}
