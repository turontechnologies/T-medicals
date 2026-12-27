package com.turontechnologies.tmedicals.modules.audit.service;

import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.repository.AuditEntryRepository;
import com.turontechnologies.tmedicals.modules.audit.service.AuditQuery.Filter;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One hospital's audit log for the Activity tab of the platform hospital page (contract §16.3). The caller checks access. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformActivity {

    private final AuditQuery query;
    private final AuditEntryRepository entries;
    private final AuditLogService log;

    /** @param recordViewsByTMedical patient records Super Admins have opened at this hospital, ever */
    public record Summary(long eventsThisMonth, Instant lastActivityAt, long peopleActiveThisMonth,
            long recordViewsByTMedical) {}

    public Page<AuditEntryResponse> list(String hospitalId, String q, Pageable pageable) {
        String text = q == null || q.isBlank() ? null : q.trim();
        Filter f = new Filter(hospitalId, false, text, null, null, null, null, null, null, null, null);
        return log.named(query.search(f, pageable), false);
    }

    public Summary summary(String hospitalId, Instant monthStart) {
        return new Summary(entries.countByHospitalIdAndAtGreaterThanEqual(hospitalId, monthStart),
                entries.lastAt(hospitalId), entries.peopleSince(hospitalId, monthStart),
                entries.countByHospitalIdAndActionContaining(hospitalId, AuditLogService.VIEW_MARK));
    }
}
