package com.turontechnologies.tmedicals.modules.audit.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import com.turontechnologies.tmedicals.modules.audit.service.AuditQuery.Filter;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.platform.service.SuperAdminAccounts;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Reading the audit log: a hospital's own (contract §15.1) and the platform's (§16.9). Newest first. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogService {

    /** The record-view actions, e.g. "Viewed patient record (Super Admin)". */
    static final String VIEW_MARK = "(Super Admin)";

    /** Written each time a Super Admin opens a patient record (contract §16.4). */
    public static final String RECORD_VIEW = "Viewed patient record " + VIEW_MARK;

    private final AuditQuery query;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;
    private final PatientLookup patients;
    private final HospitalLookup hospitals;
    private final SuperAdminAccounts superAdmins;
    private final JsonMapper json;
    private final com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository entries;

    public record HospitalQuery(String q, String entity, String entityId, String patientId, String byId,
            LocalDate from, LocalDate to) {}

    public PageResponse<AuditEntryResponse> hospital(HospitalQuery in, int page, int size) {
        currentUser.require(Module.SETTINGS, 1, "view the audit log");
        var range = calendar.range(in.from(), in.to());
        Filter f = new Filter(currentUser.hospitalId(), false, text(in.q()), text(in.entity()), text(in.entityId()),
                text(in.patientId()), text(in.byId()), null, null, range.from(), range.to());
        return PageResponse.from(named(query.search(f, pageable(page, size)), false));
    }

    public record PlatformQuery(String q, String where, String kind, LocalDate from, LocalDate to) {}

    public PageResponse<AuditEntryResponse> platform(PlatformQuery in, int page, int size) {
        currentUser.requirePlatform(PlatformArea.SETTINGS, 1, "view the audit log");
        var range = calendar.range(in.from(), in.to());
        String where = text(in.where());
        boolean platformOnly = "platform".equals(where);
        String kind = text(in.kind());
        if (kind != null && !kind.equals("super") && !kind.equals("views"))
            throw new BadRequestException("Choose super or views.");
        Filter f = new Filter(platformOnly ? null : where, platformOnly, text(in.q()), null, null, null, null,
                "super".equals(kind) ? superAdmins.allIds() : null, "views".equals(kind) ? VIEW_MARK : null,
                range.from(), range.to());
        return PageResponse.from(named(query.search(f, pageable(page, size)), true));
    }

    /** The latest entries for the dashboard, with patient names. No permission check: the caller decides. */
    public java.util.List<AuditEntryResponse> recent(String hospitalId, int limit) {
        var rows = entries.recent(hospitalId, PageRequest.of(0, limit));
        return named(new org.springframework.data.domain.PageImpl<>(rows), false).getContent();
    }

    /** Adds patient names (one query a page) and, for the platform, hospital names. */
    Page<AuditEntryResponse> named(Page<AuditEntry> rows, boolean withHospital) {
        var cards = patients.cards(rows.stream().map(AuditEntry::getPatientId).filter(Objects::nonNull).toList());
        Map<String, String> hospitalNames = new HashMap<>();
        return rows.map(e -> {
            var card = e.getPatientId() == null ? null : cards.get(e.getPatientId());
            String hospital = !withHospital || e.getHospitalId() == null ? null
                    : hospitalNames.computeIfAbsent(e.getHospitalId(), id -> hospitals.summary(id).name());
            return AuditEntryResponse.from(e, json).withNames(card == null ? null : card.name(), hospital);
        });
    }

    private static PageRequest pageable(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100));
    }

    private static String text(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
