package com.turontechnologies.tmedicals.modules.audit.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the audit trail. Always joins the caller's transaction: a change and its audit entry are
 * saved together or not at all.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEntryRepository entries;
    private final IdGenerator ids;
    private final CurrentUser currentUser;
    private final JsonMapper json;
    private final Clock clock;

    /** Records an action by the signed-in person. {@code hospitalId} is null for platform-level actions. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String hospitalId, String action, String entity, String entityId, List<FieldChange> changes) {
        recordAs(currentUser.actor(), hospitalId, action, entity, entityId, changes);
    }

    /** Records an action on a patient's record, so it shows in that patient's activity. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordForPatient(
            String hospitalId, String patientId, String action, String entity, String entityId,
            List<FieldChange> changes) {
        recordForPatientAs(currentUser.actor(), hospitalId, patientId, action, entity, entityId, changes);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordForPatientAs(
            ActorRef by, String hospitalId, String patientId, String action, String entity, String entityId,
            List<FieldChange> changes) {
        entries.save(new AuditEntry(
                ids.next(IdSequence.AUDIT), clock.instant(), by, hospitalId, action, entity, entityId, patientId,
                json.writeValueAsString(changes)));
    }

    /** For actions made while signed out, such as signing in or accepting an invitation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAs(
            ActorRef by, String hospitalId, String action, String entity, String entityId, List<FieldChange> changes) {
        entries.save(new AuditEntry(
                ids.next(IdSequence.AUDIT), clock.instant(), by, hospitalId, action, entity, entityId, null,
                json.writeValueAsString(changes)));
    }

    /** What one person did in this hospital, newest first (contract §11.8). */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse> byActor(
            String hospitalId, String byId, int page, int size) {
        return entries.findByHospitalIdAndById(hospitalId, byId, org.springframework.data.domain.PageRequest.of(
                        page, size, org.springframework.data.domain.Sort.by("at").descending().and(
                                org.springframework.data.domain.Sort.by("id").descending())))
                .map(e -> com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse.from(e, json));
    }

    /** One record someone acted on, and when they last did. */
    public record ActedOn(String entityId, java.time.Instant lastAt) {}

    /** The records this person acted on with these actions, most recent first (staff Work tab). */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ActedOn> actedOn(
            String hospitalId, String byId, java.util.Collection<String> actions, int page, int size) {
        return entries.actedOn(hospitalId, byId, actions, org.springframework.data.domain.PageRequest.of(page, size))
                .map(a -> new ActedOn(a.getEntityId(), a.getLastAt()));
    }

    /** How many times this person did these actions in [from, to). */
    @Transactional(readOnly = true)
    public long countActions(String hospitalId, String byId, java.util.Collection<String> actions,
            java.time.Instant from, java.time.Instant to) {
        return entries.countActions(hospitalId, byId, actions, from, to);
    }

    /** How many different records this person did these actions on in [from, to). */
    @Transactional(readOnly = true)
    public long countRecords(String hospitalId, String byId, java.util.Collection<String> actions,
            java.time.Instant from, java.time.Instant to) {
        return entries.countRecords(hospitalId, byId, actions, from, to);
    }
}
