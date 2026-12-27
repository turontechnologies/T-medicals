package com.turontechnologies.tmedicals.modules.audit.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.service.AuditLogService;
import com.turontechnologies.tmedicals.modules.audit.service.AuditLogService.HospitalQuery;
import com.turontechnologies.tmedicals.modules.audit.service.AuditLogService.PlatformQuery;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §15.1 and §16.9. Read only: there is no way to change or delete an entry. */
@Tag(name = "Audit")
@RestController
@RequestMapping("${app.api.base-path}")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogService log;

    @GetMapping("/audit")
    public ApiResponse<PageResponse<AuditEntryResponse>> hospital(
            @RequestParam(required = false) String q, @RequestParam(required = false) String entity,
            @RequestParam(required = false) String entityId, @RequestParam(required = false) String patientId,
            @RequestParam(required = false) String byId, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(log.hospital(new HospitalQuery(q, entity, entityId, patientId, byId, from, to), page, size));
    }

    @GetMapping("/platform/audit")
    public ApiResponse<PageResponse<AuditEntryResponse>> platform(
            @RequestParam(required = false) String q, @RequestParam(required = false) String where,
            @RequestParam(required = false) String kind, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(log.platform(new PlatformQuery(q, where, kind, from, to), page, size));
    }
}
