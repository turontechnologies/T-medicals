package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationResponse;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformPatientRecord;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformPatientRecords;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.4. Read-only: there are no writes under this path. */
@Tag(name = "Platform patients")
@RestController
@RequestMapping("${app.api.base-path}/platform/patients/{id}")
@RequiredArgsConstructor
public class PlatformPatientController {

    private final PlatformPatientRecords records;

    @GetMapping
    public ApiResponse<PlatformPatientRecord> get(@PathVariable String id) {
        return ApiResponse.ok(records.get(id));
    }

    @GetMapping("/consultations/{consultationId}")
    public ApiResponse<ConsultationResponse> consultation(@PathVariable String id, @PathVariable String consultationId) {
        return ApiResponse.ok(records.consultation(id, consultationId));
    }

    @GetMapping("/bills/{billId}")
    public ApiResponse<BillResponse> bill(@PathVariable String id, @PathVariable String billId) {
        return ApiResponse.ok(records.bill(id, billId));
    }

    @GetMapping("/prescriptions/{taskId}")
    public ApiResponse<PharmacyTaskResponse> prescription(@PathVariable String id, @PathVariable String taskId) {
        return ApiResponse.ok(records.prescription(id, taskId));
    }

    @GetMapping("/lab-requests/{taskId}")
    public ApiResponse<LabTaskResponse> labRequest(@PathVariable String id, @PathVariable String taskId) {
        return ApiResponse.ok(records.labRequest(id, taskId));
    }
}
