package com.turontechnologies.tmedicals.modules.audit.dto;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import java.time.Instant;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code AuditEntry} in domain.ts. {@code patientName} is filled in on the audit log and a staff member's
 * activity; {@code hospitalName} only on the platform's log. Both are left out when null.
 */
public record AuditEntryResponse(
        String id,
        Instant at,
        ActorRef by,
        String hospitalId,
        String action,
        String entity,
        String entityId,
        String patientId,
        List<FieldChange> changes,
        String patientName,
        String hospitalName) {

    private static final TypeReference<List<FieldChange>> CHANGES = new TypeReference<>() {};

    public static AuditEntryResponse from(AuditEntry e, JsonMapper json) {
        return new AuditEntryResponse(
                e.getId(), e.getAt(), new ActorRef(e.getById(), e.getByName(), e.getByRole()), e.getHospitalId(),
                e.getAction(), e.getEntity(), e.getEntityId(), e.getPatientId(),
                json.readValue(e.getChangesJson(), CHANGES), null, null);
    }

    public AuditEntryResponse withNames(String patientName, String hospitalName) {
        return new AuditEntryResponse(id, at, by, hospitalId, action, entity, entityId, patientId, changes,
                patientName, hospitalName);
    }
}
