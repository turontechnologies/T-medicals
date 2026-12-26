package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.service.PlatformPatients;
import com.turontechnologies.tmedicals.modules.platform.dto.HospitalOverview;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformHospitalTabs;
import com.turontechnologies.tmedicals.modules.staff.service.PlatformStaff;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.3. */
@Tag(name = "Platform hospitals")
@RestController
@RequestMapping("${app.api.base-path}/platform/hospitals/{id}")
@RequiredArgsConstructor
public class PlatformHospitalTabsController {

    private final PlatformHospitalTabs tabs;

    @GetMapping("/overview")
    public ApiResponse<HospitalOverview> overview(@PathVariable String id) {
        return ApiResponse.ok(tabs.overview(id));
    }

    @GetMapping("/patients")
    public ApiResponse<PageResponse<PlatformPatients.Row>> patients(@PathVariable String id,
            @RequestParam(required = false) String q, @RequestParam(required = false) PatientStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tabs.patients(id, q, status, page, size));
    }

    @GetMapping("/staff")
    public ApiResponse<PageResponse<PlatformStaff.Row>> staff(@PathVariable String id,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tabs.staff(id, q, page, size));
    }

    @GetMapping("/transactions")
    public ApiResponse<PageResponse<TransactionResponse>> transactions(@PathVariable String id,
            @RequestParam(required = false) String q, @RequestParam(required = false) String billId,
            @RequestParam(required = false) PaymentMethod method, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tabs.transactions(id, q, billId, method, page, size));
    }

    @GetMapping("/audit")
    public ApiResponse<PageResponse<AuditEntryResponse>> audit(@PathVariable String id,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tabs.audit(id, q, page, size));
    }
}
