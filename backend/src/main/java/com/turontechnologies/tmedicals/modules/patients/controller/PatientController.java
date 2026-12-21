package com.turontechnologies.tmedicals.modules.patients.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientInput;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientPatch;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientResponse;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRow;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientView;
import com.turontechnologies.tmedicals.modules.patients.dto.RegisteredPatient;
import com.turontechnologies.tmedicals.modules.patients.dto.StatusInput;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.service.PatientService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Patients")
@RestController
@RequestMapping("${app.api.base-path}/patients")
@RequiredArgsConstructor
public class PatientController {

    private final PatientService patients;

    @GetMapping
    public ApiResponse<PageResponse<PatientRow>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) PatientStatus status,
            @RequestParam(required = false) String sex,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(patients.list(q, status, sex,
                page(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RegisteredPatient> register(@Valid @RequestBody PatientInput input) {
        return ApiResponse.ok("Patient registered.", patients.register(input));
    }

    @GetMapping("/{id}")
    public ApiResponse<PatientView> get(@PathVariable String id) {
        return ApiResponse.ok(patients.get(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PatientResponse> update(@PathVariable String id, @Valid @RequestBody PatientPatch input) {
        return ApiResponse.ok("Patient details saved.", patients.update(id, input));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<PatientResponse> setStatus(@PathVariable String id, @Valid @RequestBody StatusInput input) {
        var result = patients.setStatus(id, input);
        return ApiResponse.ok(
                result.status() == PatientStatus.SUSPENDED ? "Patient suspended." : "Patient reactivated.", result);
    }

    @GetMapping("/{id}/history")
    public ApiResponse<List<HistoryEvent>> history(@PathVariable String id) {
        return ApiResponse.ok(patients.history(id));
    }

    @GetMapping("/{id}/bills")
    public ApiResponse<PageResponse<BillRow>> bills(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(patients.bills(id,
                page(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))));
    }

    @GetMapping("/{id}/activity")
    public ApiResponse<PageResponse<AuditEntryResponse>> activity(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(patients.activity(id,
                page(page, size, Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id")))));
    }

    private static Pageable page(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), sort);
    }
}
