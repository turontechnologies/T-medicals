package com.turontechnologies.tmedicals.common.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Who did something, stored as three columns. Map it with {@code @AttributeOverride}s for
 * {@code id}, {@code name} and {@code role}, e.g. {@code created_by_id}.
 */
@Embeddable
public record Actor(@Column(nullable = false) String id, @Column(nullable = false) String name,
        @Column(nullable = false) String role) {

    public static Actor of(ActorRef ref) {
        return new Actor(ref.id(), ref.name(), ref.role());
    }

    public ActorRef ref() {
        return new ActorRef(id, name, role);
    }
}
