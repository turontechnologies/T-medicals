package com.turontechnologies.tmedicals.modules.hospital.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalPatch;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalSettingsResponse;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalSettingsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Contract §13.1–13.2. */
@Tag(name = "Settings")
@RestController
@RequestMapping("${app.api.base-path}/settings/hospital")
@RequiredArgsConstructor
public class HospitalSettingsController {

    private final HospitalSettingsService settings;

    @GetMapping
    public ApiResponse<HospitalSettingsResponse> get() {
        return ApiResponse.ok(settings.get());
    }

    @PatchMapping
    public ApiResponse<HospitalSettingsResponse> update(@Valid @RequestBody HospitalPatch input) {
        return ApiResponse.ok("Hospital details saved.", settings.update(input));
    }
}
