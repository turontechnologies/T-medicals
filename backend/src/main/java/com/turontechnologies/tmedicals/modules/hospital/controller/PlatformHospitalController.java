package com.turontechnologies.tmedicals.modules.hospital.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalInput;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalPatch;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalResponse;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalStatusInput;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import com.turontechnologies.tmedicals.modules.hospital.service.PlatformHospitalService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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

@Tag(name = "Platform: hospitals")
@RestController
@RequestMapping("${app.api.base-path}/platform/hospitals")
@RequiredArgsConstructor
public class PlatformHospitalController {

    private final PlatformHospitalService hospitals;

    @GetMapping
    public ApiResponse<PageResponse<HospitalResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) HospitalStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), Sort.by("name", "id"));
        return ApiResponse.ok(hospitals.list(q, status, pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<HospitalResponse> onboard(@Valid @RequestBody HospitalInput input) {
        return ApiResponse.ok(hospitals.onboard(input));
    }

    @GetMapping("/{id}")
    public ApiResponse<HospitalResponse> get(@PathVariable String id) {
        return ApiResponse.ok(hospitals.get(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<HospitalResponse> update(@PathVariable String id, @Valid @RequestBody HospitalPatch input) {
        return ApiResponse.ok(hospitals.update(id, input));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<HospitalResponse> changeStatus(
            @PathVariable String id, @Valid @RequestBody HospitalStatusInput input) {
        return ApiResponse.ok(hospitals.changeStatus(id, input.status()));
    }
}
