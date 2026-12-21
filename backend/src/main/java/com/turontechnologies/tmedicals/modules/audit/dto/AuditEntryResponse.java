package com.turontechnologies.tmedicals.modules.audit.dto;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import java.time.Instant;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** {@code AuditEntry} in domain.ts. */
public record AuditEntryResponse(
        String id,
        Instant at,
        ActorRef by,
        String hospitalId,
        String action,
        String entity,
        String entityId,
        String patientId,
        List<FieldChange> changes) {

    private static final TypeReference<List<FieldChange>> CHANGES = new TypeReference<>() {};

    public static AuditEntryResponse from(AuditEntry e, JsonMapper json) {
        return new AuditEntryResponse(
                e.getId(), e.getAt(), new ActorRef(e.getById(), e.getByName(), e.getByRole()), e.getHospitalId(),
                e.getAction(), e.getEntity(), e.getEntityId(), e.getPatientId(),
                json.readValue(e.getChangesJson(), CHANGES));
    }
}
