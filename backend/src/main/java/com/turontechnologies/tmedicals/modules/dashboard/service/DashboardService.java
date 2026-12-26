package com.turontechnologies.tmedicals.modules.dashboard.service;

import com.turontechnologies.tmedicals.common.exception.ForbiddenException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditLogService;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Activity;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.PatientName;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.UserKind;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The hospital home screen (contract §4.1, story HA-01). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    static final int MAX_ATTENTION = 8;
    static final int RECENT = 8;

    private final CurrentUser currentUser;
    private final List<DashboardSource> sources;
    private final HospitalLookup hospitals;
    private final AuditLogService audit;

    public DashboardResponse get() {
        AuthenticatedUser me = currentUser.get();
        if (me.kind() != UserKind.STAFF) throw new ForbiddenException("Only hospital staff have a dashboard.");
        DashboardParts parts = new DashboardParts();
        sources.forEach(s -> s.contribute(parts, me));
        List<Activity> recent = audit.recent(me.hospitalId(), RECENT).stream()
                .map(e -> new Activity(e.id(), e.at(), e.action(), e.entity(), e.entityId(), e.by(),
                        e.patientId() == null || e.patientName() == null ? null
                                : new PatientName(e.patientId(), e.patientName())))
                .toList();
        return new DashboardResponse(firstName(me.name()), hospitals.summary(me.hospitalId()).name(), parts.tiles(),
                parts.queue(), parts.attention(MAX_ATTENTION), recent, parts.onDuty());
    }

    /** "Dr. Kemi Ade" → "Kemi", as {@code greeting} in format.ts. */
    static String firstName(String name) {
        String n = name == null ? "" : name.trim().replaceFirst("^Dr\\.\\s*", "");
        return n.isEmpty() ? "" : n.split("\\s+")[0];
    }
}
