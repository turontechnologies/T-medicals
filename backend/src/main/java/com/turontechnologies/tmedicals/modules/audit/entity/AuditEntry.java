package com.turontechnologies.tmedicals.modules.audit.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** Append-only: Hibernate never updates these rows and there is no delete path. */
@Entity
@Immutable
@Table(name = "audit_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEntry implements Persistable<String> {

    @Id
    private String id;

    @Column(name = "at", nullable = false)
    private Instant at;

    @Column(name = "by_id", nullable = false)
    private String byId;

    @Column(name = "by_name", nullable = false)
    private String byName;

    @Column(name = "by_role", nullable = false)
    private String byRole;

    @Column(name = "hospital_id")
    private String hospitalId;

    @Column(nullable = false)
    private String action;

    @Column(nullable = false)
    private String entity;

    @Column(name = "entity_id", nullable = false)
    private String entityId;

    @Column(name = "patient_id")
    private String patientId;

    @Column(name = "changes_json", nullable = false, length = Length.LONG32)
    private String changesJson;

    public AuditEntry(
            String id, Instant at, ActorRef by, String hospitalId, String action, String entity, String entityId,
            String patientId, String changesJson) {
        this.id = id;
        this.at = at;
        this.byId = by.id();
        this.byName = by.name();
        this.byRole = by.role();
        this.hospitalId = hospitalId;
        this.action = action;
        this.entity = entity;
        this.entityId = entityId;
        this.patientId = patientId;
        this.changesJson = changesJson;
    }

    @Override
    public boolean isNew() {
        return true;
    }
}
